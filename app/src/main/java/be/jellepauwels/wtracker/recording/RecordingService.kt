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
import be.jellepauwels.wtracker.settings.AppSettings
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.HikeState
import be.jellepauwels.wtracker.data.PointFlag
import be.jellepauwels.wtracker.data.TrackPoint
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.data.height
import be.jellepauwels.wtracker.location.GnssFullTracking
import be.jellepauwels.wtracker.settings.BodySettings
import be.jellepauwels.wtracker.stats.Run
import be.jellepauwels.wtracker.stats.RunEnd
import be.jellepauwels.wtracker.stats.StatsCalculator
import be.jellepauwels.wtracker.stats.ElevationCalculator
import be.jellepauwels.wtracker.stats.HikeStats
import be.jellepauwels.wtracker.stats.StatsPoint
import be.jellepauwels.wtracker.trackfilter.FilterEvent
import be.jellepauwels.wtracker.trackfilter.FilterResult
import be.jellepauwels.wtracker.trackfilter.Flag
import be.jellepauwels.wtracker.trackfilter.RawPoint
import be.jellepauwels.wtracker.trackfilter.TrackFilter
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Records a hike: foreground service of type "location", so it keeps running with the
 * screen off. Every GPS point is written to the database right away; the GPS filters
 * ([TrackFilter]) decide which points count, and [StatsCalculator] makes the statistics.
 * Only started from the app (user taps "Record"); no background location permission.
 */
class RecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Points are written in order, one at a time. */
    private val writeLock = Mutex()
    private val dao by lazy { WandelDatabase.get(this).hikeDao() }
    private val locationManager by lazy { getSystemService(LOCATION_SERVICE) as LocationManager }
    private val fullTracking by lazy { GnssFullTracking(this) }
    private var heights: Heights? = null
    /** GPS altitude minus height above sea level here; changes only slowly over a country. */
    @Volatile private var geoidOffset: Double? = null
    private val notificationManager by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }
    private val listener = LocationListener { onLocation(it) }

    private var starting = false
    private var filter = TrackFilter()
    private var segment = 0
    /** Stretches between Start/Resume and Pause/Stop/vehicle (wall clock). */
    private val runs = mutableListOf<Run>()
    /** Points that count, for the statistics. */
    private val statsPoints = mutableListOf<StatsPoint>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_STOP -> stop()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_CONTINUE -> continueHike(intent.getLongExtra(EXTRA_HIKE_ID, -1))
            else -> stopSelf() // Restarted by the system without a command: nothing to do.
        }
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        createChannels()
        if (heights == null) heights = Heights(this)
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(null),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
    }

    private fun start() {
        if (starting || RecordingState.recording.value != null) return
        starting = true
        startInForeground()
        filter = TrackFilter()
        segment = 0
        runs.clear()
        statsPoints.clear()
        scope.launch {
            val now = System.currentTimeMillis()
            val id = writeLock.withLock { dao.insertHike(Hike(startTime = now)) }
            launch(Dispatchers.Main) {
                if (!starting) return@launch
                starting = false
                runs += Run(now)
                RecordingState.mutableTrack.value = emptyList()
                RecordingState.mutableProfile.value = emptyList()
                RecordingState.mutable.value = Recording(hikeId = id)
                saveRuns()
                requestLocation()
            }
        }
    }

    private fun stop() {
        starting = false
        locationManager.removeUpdates(listener)
        fullTracking.stop()
        notificationManager.cancel(ALERT_ID)
        val recording = RecordingState.recording.value
        val end = System.currentTimeMillis()
        closeRun(end, RunEnd.Manual)
        // The numbers of the summary: the same calculation the summary screen repeats later.
        val final = if (recording != null && runs.isNotEmpty()) computeStats(end) else null
        val finalRuns = recording?.let { HikeReplay.toHikeRuns(it.hikeId, runs) }
        RecordingState.mutable.value = null
        RecordingState.mutableTrack.value = emptyList()
        RecordingState.mutableProfile.value = emptyList()
        scope.launch {
            withContext(NonCancellable) {
                writeLock.withLock {
                    recording?.let { r ->
                        finalRuns?.let { dao.replaceRuns(r.hikeId, it) }
                        dao.hike(r.hikeId)?.let {
                            dao.updateHike(
                                it.copy(
                                    endTime = end,
                                    state = HikeState.Finished,
                                    distanceM = final?.distanceM ?: 0.0,
                                    totalMs = final?.totalMs ?: 0,
                                    ascentM = final?.elevation?.ascentM ?: 0.0,
                                    kcal = final?.kcal,
                                ),
                            )
                        }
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
     * Continues a hike that was interrupted (app closed by the system, crash): the saved
     * points go through the filters again, then recording goes on in a new segment.
     * The time the app was not running does not count.
     */
    private fun continueHike(hikeId: Long) {
        if (starting || RecordingState.recording.value != null) return
        starting = true
        startInForeground()
        scope.launch {
            val (hike, points, savedRuns) = writeLock.withLock {
                val found = dao.hike(hikeId)
                if (found != null) Triple(found, dao.points(hikeId), HikeReplay.runsFrom(dao.runs(hikeId)))
                else Triple(null, emptyList(), emptyList())
            }
            if (hike == null) {
                launch(Dispatchers.Main) {
                    starting = false
                    ServiceCompat.stopForeground(this@RecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return@launch
            }
            launch(Dispatchers.Main) {
                if (!starting) return@launch
                starting = false
                filter = TrackFilter()
                runs.clear()
                statsPoints.clear()
                RecordingState.mutableTrack.value = emptyList()
                var previous: TrackPoint? = null
                for (p in points) {
                    if (previous == null || previous.segment != p.segment) {
                        previous?.let { closeRun(it.time, RunEnd.Manual) }
                        runs += Run(p.time)
                        filter.newSegment()
                        RecordingState.newSegment()
                    }
                    // All points through the filter, exactly as live (see HikeReplay).
                    val raw = RawPoint(p.time, p.lat, p.lon, p.accuracy, p.speed)
                    applyResult(raw, filter.add(raw), p.height)
                    previous = p
                }
                previous?.let { closeRun(it.time, RunEnd.Manual) }
                // Saved pause times are more exact than the segments; the open run ends at the last point.
                if (savedRuns.isNotEmpty()) {
                    runs.clear()
                    runs += savedRuns.map { if (it.end == null) it.copy(end = maxOf(previous?.time ?: it.start, it.start)) else it }
                }
                segment = (points.maxOfOrNull { it.segment } ?: -1) + 1
                filter.newSegment()
                RecordingState.newSegment()
                val now = System.currentTimeMillis()
                runs += Run(now)
                val elapsed = runs.dropLast(1).sumOf { (it.end ?: it.start) - it.start }
                RecordingState.mutable.value = Recording(
                    hikeId = hikeId,
                    elapsedBeforeMs = elapsed,
                    stats = computeStats(now),
                )
                saveRuns()
                setHikeState(hikeId, HikeState.Recording)
                requestLocation()
            }
        }
    }

    /**
     * Manual pause: time stops and full GNSS tracking turns off to save battery.
     * A low-frequency GPS watch stays active so walking off from roughly the same spot
     * resumes the recording automatically (but leaving by car/bus/train never does).
     */
    private fun pause() {
        val recording = RecordingState.recording.value ?: return
        if (recording.paused) return
        fullTracking.stop()
        filter.pause()
        if (filter.canAutoResume) {
            requestPauseWatchLocation()
        } else {
            locationManager.removeUpdates(listener)
        }
        closeRun(System.currentTimeMillis(), RunEnd.Manual)
        val paused = recording.copy(
            paused = true,
            elapsedBeforeMs = recording.elapsedMs(),
            runningSince = null,
        )
        RecordingState.mutable.value = paused
        notificationManager.notify(NOTIFICATION_ID, buildNotification(paused))
        setHikeState(recording.hikeId, HikeState.Paused)
    }

    /** Resume after a manual pause or after a vehicle. */
    private fun resume() {
        val recording = RecordingState.recording.value ?: return
        if (!recording.paused) return
        notificationManager.cancel(ALERT_ID)
        segment++
        filter.newSegment() // Do not count the distance covered during the pause.
        RecordingState.newSegment()
        runs += Run(System.currentTimeMillis())
        saveRuns()
        val running = recording.copy(paused = false, vehicle = false, runningSince = SystemClock.elapsedRealtime())
        RecordingState.mutable.value = running
        notificationManager.notify(NOTIFICATION_ID, buildNotification(running))
        setHikeState(recording.hikeId, HikeState.Recording)
        if (!recording.vehicle) requestLocation() // After a vehicle the GPS is already at full rate.
    }

    private fun closeRun(end: Long, endedBy: RunEnd) {
        val last = runs.lastOrNull() ?: return
        if (last.end == null) runs[runs.size - 1] = last.copy(end = maxOf(end, last.start), endedBy = endedBy)
        saveRuns()
    }

    /** Keeps the pause times in the database, so the hike can be recalculated exactly later. */
    private fun saveRuns() {
        val hikeId = RecordingState.recording.value?.hikeId ?: return
        val copy = HikeReplay.toHikeRuns(hikeId, runs)
        scope.launch { writeLock.withLock { dao.replaceRuns(hikeId, copy) } }
    }

    private fun setHikeState(hikeId: Long, state: HikeState) {
        scope.launch {
            writeLock.withLock { dao.hike(hikeId)?.let { dao.updateHike(it.copy(state = state)) } }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestLocation() {
        locationManager.removeUpdates(listener)
        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER,
            AppSettings.get(this).gpsIntervalS * 1000L,
            0f,
            listener,
            Looper.getMainLooper(),
        )
        fullTracking.start()
    }

    @SuppressLint("MissingPermission")
    private fun requestPauseWatchLocation() {
        locationManager.removeUpdates(listener)
        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER, PAUSE_INTERVAL_MS, 0f, listener, Looper.getMainLooper(),
        )
    }

    private fun onLocation(location: Location) {
        val recording = RecordingState.recording.value ?: return
        val raw = RawPoint(
            time = location.time,
            lat = location.latitude,
            lon = location.longitude,
            accuracy = if (location.hasAccuracy()) location.accuracy else null,
            speed = if (location.hasSpeed()) location.speed else null,
            altitude = if (location.hasAltitude()) location.altitude else null,
        )
        val result = filter.add(raw)
        // Manual pause watch: only persist points if walking actually resumed near the pause spot.
        if (recording.paused && !recording.vehicle) {
            when (result.event) {
                FilterEvent.AutoResumed -> onAutoResumed(recording, result)
                FilterEvent.PauseMovedAway -> {
                    locationManager.removeUpdates(listener)
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(recording))
                    notifyAlert(R.string.pause_moved_title, R.string.pause_moved_text)
                }
                else -> Unit
            }
            return
        }

        val gpsAltitude = raw.altitude
        val elevation = heights?.elevation(location.latitude, location.longitude)
        // Fallback without elevation data: GPS altitude corrected with the last known offset.
        val offset = geoidOffset
        applyResult(raw, result, elevation ?: if (gpsAltitude != null && offset != null) gpsAltitude - offset else null)

        val point = TrackPoint(
            hikeId = recording.hikeId,
            time = location.time,
            lat = location.latitude,
            lon = location.longitude,
            altitude = gpsAltitude,
            elevation = elevation,
            accuracy = raw.accuracy,
            speed = raw.speed,
            flag = result.flag.toPointFlag(),
            segment = segment,
        )
        scope.launch {
            val msl = gpsAltitude?.let { heights?.altitudeMsl(point.lat, point.lon, it) }
            if (msl != null) geoidOffset = gpsAltitude - msl
            writeLock.withLock {
                dao.insertPoint(point.copy(altitudeMsl = msl))
                result.relabel.forEach { (p, flag) -> dao.setFlag(recording.hikeId, p.time, flag.toPointFlag()) }
            }
        }

        var updated = RecordingState.recording.value ?: return
        when (result.event) {
            FilterEvent.VehicleDetected -> {
                // The vehicle stretch started at the first fast point.
                val since = result.relabel.firstOrNull()?.first?.time ?: raw.time
                closeRun(since, RunEnd.Vehicle)
                updated = updated.copy(
                    paused = true,
                    vehicle = true,
                    elapsedBeforeMs = (updated.elapsedMs() - (raw.time - since)).coerceAtLeast(0),
                    runningSince = null,
                )
                notifyAlert(R.string.vehicle_title, R.string.vehicle_text)
            }
            FilterEvent.WalkingAgain -> notifyAlert(R.string.walking_again_title, R.string.walking_again_text)
            FilterEvent.AutoResumed, FilterEvent.PauseMovedAway, null -> Unit
        }
        val now = System.currentTimeMillis()
        updated = updated.copy(stats = computeStats(now))
        RecordingState.mutable.value = updated
        notificationManager.notify(NOTIFICATION_ID, buildNotification(updated))
    }

    /** Automatically resumes after a manual pause when steady walking starts near the pause spot. */
    private fun onAutoResumed(recording: Recording, result: FilterResult) {
        val resumedPoints = result.drawn
        if (resumedPoints.isEmpty()) return
        notificationManager.cancel(ALERT_ID)
        segment++
        val newSegmentNumber = segment
        val firstTime = resumedPoints.first().time
        val runStart = maxOf(firstTime, runs.lastOrNull()?.end ?: firstTime)
        runs += Run(runStart)
        saveRuns()
        RecordingState.newSegment()
        val offset = geoidOffset
        val dbPoints = resumedPoints.mapIndexed { index, p ->
            val stepDistance = if (index == 0) 0.0 else TrackFilter.distance(resumedPoints[index - 1], p)
            val elevation = heights?.elevation(p.lat, p.lon)
            val height = elevation ?: if (p.altitude != null && offset != null) p.altitude - offset else null
            statsPoints += StatsPoint(p.time, p.lat, p.lon, stepDistance, height)
            RecordingState.addPoint(LatLon(p.lat, p.lon))
            TrackPoint(
                hikeId = recording.hikeId,
                time = p.time,
                lat = p.lat,
                lon = p.lon,
                altitude = p.altitude,
                elevation = elevation,
                accuracy = p.accuracy,
                speed = p.speed,
                flag = PointFlag.Valid,
                segment = newSegmentNumber,
            )
        }
        scope.launch {
            val withMsl = dbPoints.map { pt ->
                val msl = pt.altitude?.let { heights?.altitudeMsl(pt.lat, pt.lon, it) }
                if (msl != null && pt.altitude != null) geoidOffset = pt.altitude - msl
                pt.copy(altitudeMsl = msl)
            }
            writeLock.withLock {
                withMsl.forEach { dao.insertPoint(it) }
                dao.hike(recording.hikeId)?.let { dao.updateHike(it.copy(state = HikeState.Recording)) }
            }
        }
        val now = System.currentTimeMillis()
        val resumedAgoMs = (now - runStart).coerceIn(0, 120_000L)
        val running = recording.copy(
            paused = false,
            vehicle = false,
            runningSince = SystemClock.elapsedRealtime() - resumedAgoMs,
            stats = computeStats(now),
        )
        RecordingState.mutable.value = running
        notificationManager.notify(NOTIFICATION_ID, buildNotification(running))
        notifyAutoResumed()
        requestLocation()
    }

    /** Statistics and elevation profile of everything recorded so far. */
    private fun computeStats(now: Long): HikeStats {
        RecordingState.mutableProfile.value = ElevationCalculator.profile(runs, statsPoints)
        return StatsCalculator.compute(runs, statsPoints, now, BodySettings.body(this))
    }

    /** Statistics and drawn track for one filtered point. */
    private fun applyResult(raw: RawPoint, result: FilterResult, height: Double?) {
        if (result.flag == Flag.Valid || result.flag == Flag.Estimated) {
            statsPoints += StatsPoint(raw.time, raw.lat, raw.lon, result.distanceM, height)
        }
        if (result.newSegment) RecordingState.newSegment()
        result.drawn.forEach { RecordingState.addPoint(LatLon(it.lat, it.lon)) }
    }

    private fun Flag.toPointFlag() = when (this) {
        Flag.Valid -> PointFlag.Valid
        Flag.Outlier -> PointFlag.Outlier
        Flag.Estimated -> PointFlag.Estimated
        Flag.Vehicle -> PointFlag.Vehicle
    }

    private fun createChannels() {
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW),
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL_ID, getString(R.string.alert_channel), NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(code: Int, action: String) = PendingIntent.getService(
        this, code, Intent(this, RecordingService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Vehicle detected / walking again / moved during pause: pops up with Stop and Resume. */
    private fun notifyAlert(title: Int, text: Int) {
        val alert = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle(getString(title))
            .setContentText(getString(text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(getString(text)))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, getString(R.string.recording_resume), action(3, ACTION_RESUME))
            .addAction(0, getString(R.string.vehicle_stop), action(4, ACTION_STOP))
            .build()
        notificationManager.notify(ALERT_ID, alert)
    }

    /** Quiet confirmation that recording resumed automatically after a break. */
    private fun notifyAutoResumed() {
        val info = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle(getString(R.string.auto_resumed_title))
            .setContentText(getString(R.string.auto_resumed_text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        notificationManager.notify(ALERT_ID, info)
    }

    private fun buildNotification(recording: Recording?): Notification {
        val paused = recording?.paused == true
        val distance = formatDistance(this, recording?.distanceM ?: 0.0)
        val title = when {
            recording?.vehicle == true -> R.string.vehicle_title
            paused -> R.string.recording_paused_title
            else -> R.string.recording_title
        }
        val contentText = when {
            paused && !recording.vehicle && filter.canAutoResume ->
                getString(R.string.recording_paused_auto_text, formatDuration(recording.elapsedMs()), distance)
            paused ->
                getString(R.string.recording_paused_text, formatDuration(recording.elapsedMs()), distance)
            else -> distance
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle(getString(title))
            .setContentText(contentText)
            .setContentIntent(openApp())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0,
                getString(if (paused) R.string.recording_resume else R.string.recording_pause),
                action(2, if (paused) ACTION_RESUME else ACTION_PAUSE),
            )
            .addAction(0, getString(R.string.recording_stop), action(1, ACTION_STOP))
        if (recording != null && recording.runningSince != null) {
            // The system counts the time up by itself.
            builder.setUsesChronometer(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis() - recording.elapsedMs())
        }
        return builder.build()
    }

    override fun onDestroy() {
        heights?.close()
        heights = null
        locationManager.removeUpdates(listener)
        fullTracking.stop()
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
        private const val ALERT_CHANNEL_ID = "recording_alerts"
        private const val NOTIFICATION_ID = 1
        private const val ALERT_ID = 2
        /** Low-frequency GPS watch during manual pause, to auto-resume when walking resumes nearby. */
        private const val PAUSE_INTERVAL_MS = 10_000L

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
