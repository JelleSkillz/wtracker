package be.jellepauwels.wtracker.recording

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import be.jellepauwels.wtracker.MainActivity
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.HikeState
import be.jellepauwels.wtracker.data.PointFlag
import be.jellepauwels.wtracker.data.TrackPoint
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Records a hike: foreground service of type "location", so it keeps running with the
 * screen off. Every GPS point is written to the database right away.
 * Only started from the app (user taps "Record"); no background location permission.
 */
class RecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Points are written in order, one at a time. */
    private val writeLock = Mutex()
    private val dao by lazy { WandelDatabase.get(this).hikeDao() }
    private val locationManager by lazy { getSystemService(LOCATION_SERVICE) as LocationManager }
    private val notificationManager by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }
    private val listener = LocationListener { onLocation(it) }

    private var counter = DistanceCounter()
    private var segment = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_STOP -> stop()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_CONTINUE -> continueHike(intent.getLongExtra(EXTRA_HIKE_ID, -1))
            else -> stopSelf() // Restarted by the system without a command: nothing to do yet.
        }
        return START_NOT_STICKY
    }

    private fun start() {
        if (RecordingState.recording.value != null) return
        createChannel()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(null),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        counter = DistanceCounter()
        segment = 0
        scope.launch {
            val id = dao.insertHike(Hike(startTime = System.currentTimeMillis()))
            RecordingState.mutableTrack.value = emptyList()
            RecordingState.mutable.value = Recording(hikeId = id)
            launch(Dispatchers.Main) { requestLocation() }
        }
    }

    private fun stop() {
        locationManager.removeUpdates(listener)
        val recording = RecordingState.recording.value
        RecordingState.mutable.value = null
        RecordingState.mutableTrack.value = emptyList()
        scope.launch {
            writeLock.withLock {
                recording?.let { r ->
                    dao.hike(r.hikeId)?.let {
                        dao.updateHike(it.copy(endTime = System.currentTimeMillis(), state = HikeState.Finished))
                    }
                }
            }
            launch(Dispatchers.Main) {
                ServiceCompat.stopForeground(this@RecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    /**
     * Continues a hike that was interrupted (app closed by the system, crash): distance,
     * time and track are recalculated from the saved points, then recording goes on in a
     * new segment. The time the app was not running does not count.
     */
    private fun continueHike(hikeId: Long) {
        if (RecordingState.recording.value != null) return
        createChannel()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(null),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        scope.launch {
            val hike = dao.hike(hikeId)
            if (hike == null) {
                launch(Dispatchers.Main) { stopSelf() }
                return@launch
            }
            val points = dao.points(hikeId)
            counter = DistanceCounter()
            RecordingState.mutableTrack.value = emptyList()
            var elapsed = 0L
            var previous: TrackPoint? = null
            for (p in points) {
                if (previous != null && previous.segment != p.segment) {
                    counter.newSegment()
                    RecordingState.newSegment()
                } else if (previous != null) {
                    elapsed += p.time - previous.time
                }
                if (p.flag == PointFlag.Valid && p.accuracy != null &&
                    counter.add(p.lat, p.lon, p.accuracy, p.speed)
                ) {
                    RecordingState.addPoint(LatLon(p.lat, p.lon))
                }
                previous = p
            }
            segment = (points.maxOfOrNull { it.segment } ?: -1) + 1
            counter.newSegment()
            RecordingState.newSegment()
            dao.updateHike(hike.copy(state = HikeState.Recording))
            RecordingState.mutable.value = Recording(
                hikeId = hikeId,
                distanceM = counter.distanceM,
                elapsedBeforeMs = elapsed,
            )
            launch(Dispatchers.Main) { requestLocation() }
        }
    }

    /** Manual pause: GPS off, time stops. Points before and after are separate segments. */
    private fun pause() {
        val recording = RecordingState.recording.value ?: return
        if (recording.paused) return
        locationManager.removeUpdates(listener)
        val paused = recording.copy(
            paused = true,
            elapsedBeforeMs = recording.elapsedMs(),
            runningSince = null,
        )
        RecordingState.mutable.value = paused
        notificationManager.notify(NOTIFICATION_ID, buildNotification(paused))
        setHikeState(recording.hikeId, HikeState.Paused)
    }

    private fun resume() {
        val recording = RecordingState.recording.value ?: return
        if (!recording.paused) return
        segment++
        counter.newSegment() // Do not count the distance walked during the pause.
        RecordingState.newSegment()
        val running = recording.copy(paused = false, runningSince = SystemClock.elapsedRealtime())
        RecordingState.mutable.value = running
        notificationManager.notify(NOTIFICATION_ID, buildNotification(running))
        setHikeState(recording.hikeId, HikeState.Recording)
        requestLocation()
    }

    private fun setHikeState(hikeId: Long, state: HikeState) {
        scope.launch {
            writeLock.withLock { dao.hike(hikeId)?.let { dao.updateHike(it.copy(state = state)) } }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestLocation() {
        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER, INTERVAL_MS, 0f, listener, Looper.getMainLooper(),
        )
    }

    private fun onLocation(location: Location) {
        val recording = RecordingState.recording.value ?: return
        if (recording.paused) return
        val valid = location.hasAccuracy() && location.accuracy <= DistanceCounter.MAX_ACCURACY_M
        if (valid && counter.add(
                location.latitude, location.longitude, location.accuracy,
                if (location.hasSpeed()) location.speed else null,
            )
        ) {
            RecordingState.addPoint(LatLon(location.latitude, location.longitude))
        }
        RecordingState.mutable.value = recording.copy(distanceM = counter.distanceM)
        notificationManager.notify(NOTIFICATION_ID, buildNotification(RecordingState.recording.value))

        val point = TrackPoint(
            hikeId = recording.hikeId,
            time = location.time,
            lat = location.latitude,
            lon = location.longitude,
            altitude = if (location.hasAltitude()) location.altitude else null,
            accuracy = if (location.hasAccuracy()) location.accuracy else null,
            speed = if (location.hasSpeed()) location.speed else null,
            flag = if (valid) PointFlag.Valid else PointFlag.Outlier,
            segment = segment,
        )
        scope.launch { writeLock.withLock { dao.insertPoint(point) } }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW,
        )
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(recording: Recording?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val paused = recording?.paused == true
        val pauseOrResume = PendingIntent.getService(
            this, 2,
            Intent(this, RecordingService::class.java).setAction(if (paused) ACTION_RESUME else ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val distance = formatDistance(this, recording?.distanceM ?: 0.0)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle(getString(if (paused) R.string.recording_paused_title else R.string.recording_title))
            .setContentText(
                if (paused) getString(R.string.recording_paused_text, formatDuration(recording.elapsedMs()), distance)
                else distance,
            )
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(if (paused) R.string.recording_resume else R.string.recording_pause), pauseOrResume)
            .addAction(0, getString(R.string.recording_stop), stop)
        if (recording != null && recording.runningSince != null) {
            // The system counts the time up by itself.
            builder.setUsesChronometer(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis() - recording.elapsedMs())
        }
        return builder.build()
    }

    override fun onDestroy() {
        locationManager.removeUpdates(listener)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val ACTION_PAUSE = "pause"
        private const val ACTION_RESUME = "resume"
        private const val ACTION_CONTINUE = "continue"
        private const val EXTRA_HIKE_ID = "hikeId"
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 1
        private const val INTERVAL_MS = 1000L


        fun start(context: Context) {
            ContextCompat.startForegroundService(context, intent(context, ACTION_START))
        }
        fun stop(context: Context) {
            context.startService(intent(context, ACTION_STOP))
        }
        fun pause(context: Context) {
            context.startService(intent(context, ACTION_PAUSE))
        }
        fun resume(context: Context) {
            context.startService(intent(context, ACTION_RESUME))
        }

        /** Continue an interrupted hike, see [continueHike]. */
        fun continueHike(context: Context, hikeId: Long) {
            ContextCompat.startForegroundService(
                context, intent(context, ACTION_CONTINUE).putExtra(EXTRA_HIKE_ID, hikeId),
            )
        }

        private fun intent(context: Context, action: String) =
            Intent(context, RecordingService::class.java).setAction(action)
    }
}
