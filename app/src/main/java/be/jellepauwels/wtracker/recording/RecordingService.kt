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

    /** Last point that was counted for the distance. */
    private var lastValid: Location? = null
    private var segment = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_STOP -> stop()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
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
        scope.launch {
            val id = dao.insertHike(Hike(startTime = System.currentTimeMillis()))
            RecordingState.mutable.value = Recording(hikeId = id)
            launch(Dispatchers.Main) { requestLocation() }
        }
    }

    private fun stop() {
        locationManager.removeUpdates(listener)
        val recording = RecordingState.recording.value
        RecordingState.mutable.value = null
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
        lastValid = null // Do not count the distance walked during the pause.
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
        val valid = location.hasAccuracy() && location.accuracy <= MAX_ACCURACY_M
        var distance = recording.distanceM
        if (valid) {
            val anchor = lastValid
            if (anchor == null) {
                // Start counting only once the GPS is accurate enough.
                if (location.accuracy <= START_ACCURACY_M) lastValid = location
            } else {
                // Standing still, the GPS position wanders around: only count a step when
                // the GPS says we are moving, or when we clearly moved away from the anchor.
                val step = anchor.distanceTo(location)
                val moving = location.hasSpeed() && location.speed >= MOVING_SPEED_MS
                if (moving || step > location.accuracy) {
                    distance += step
                    lastValid = location
                }
            }
        }
        RecordingState.mutable.value = recording.copy(distanceM = distance)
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
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 1
        private const val INTERVAL_MS = 1000L

        /** Points less accurate than this do not count (phase 5 adds more filters). */
        private const val MAX_ACCURACY_M = 25f

        /** Distance only starts counting once a point is at least this accurate. */
        private const val START_ACCURACY_M = 20f

        /** About 1.8 km/h: below this the GPS says we are standing still. */
        private const val MOVING_SPEED_MS = 0.5f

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

        private fun intent(context: Context, action: String) =
            Intent(context, RecordingService::class.java).setAction(action)
    }
}
