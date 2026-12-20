package be.jellepauwels.wtracker.trackfilter

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** One raw GPS point. [id] is opaque for the filter (e.g. the database id). */
data class RawPoint(
    val time: Long,
    val lat: Double,
    val lon: Double,
    /** Horizontal accuracy (m), null = unknown. */
    val accuracy: Float?,
    /** GPS (Doppler) speed (m/s), null = unknown. */
    val speed: Float?,
    val id: Long = 0,
    /** GPS altitude (m), if known. */
    val altitude: Double? = null,
)

/** Whether a point counts. Same meaning as the flag stored per track point. */
enum class Flag { Valid, Outlier, Estimated, Vehicle }

enum class FilterEvent {
    /** Faster than walking for a while: pause the recording and ask Stop / Resume. */
    VehicleDetected,

    /** Back at walking pace after a vehicle: ask whether to resume. */
    WalkingAgain,

    /** Started walking again near the pause spot: recording resumed automatically. */
    AutoResumed,

    /** Moved far away or at vehicle speed during a manual pause: auto-resume disabled. */
    PauseMovedAway,
}

/**
 * Result for one new point.
 * @param flag flag of the new point.
 * @param distanceM distance that now counts (can include an earlier stretch after a signal loss).
 * @param relabel earlier points whose flag changed (recovery after a signal loss, vehicle).
 * @param newSegment the track line breaks before this point (do not draw a line across).
 * @param drawn points that are now part of the drawn track, in order.
 */
data class FilterResult(
    val flag: Flag,
    val distanceM: Double = 0.0,
    val relabel: List<Pair<RawPoint, Flag>> = emptyList(),
    val newSegment: Boolean = false,
    val drawn: List<RawPoint> = emptyList(),
    val event: FilterEvent? = null,
)

/**
 * GPS filters (README "Bescherming tegen foute GPS-punten en voertuigen"), point by point,
 * so the same code works live and for recalculating a saved hike. No Android code: it is
 * tested with plain unit tests.
 */
class TrackFilter(private val config: FilterConfig = FilterConfig()) {

    /** Last point that counts: distance is measured from here. */
    private var anchor: RawPoint? = null
    /** Last point that passed the jump filter (used to detect signal loss). */
    private var lastGood: RawPoint? = null
    /** After a signal loss: good points in a row that are not confirmed yet. */
    private val candidates = mutableListOf<RawPoint>()
    private var previousRaw: RawPoint? = null

    // Vehicle detection.
    private var fastSince: Long? = null
    private var inVehicle = false
    private var slowSince: Long? = null
    private var walkingAgainSent = false
    private val fastPoints = mutableListOf<RawPoint>()

    // Manual pause watch (auto-resume if walking resumes near the pause spot).
    private var manualPause = false
    private var pauseAnchor: RawPoint? = null
    private var displacedDuringPause = false
    private var pauseMovedSent = false
    private val resumeCandidates = mutableListOf<RawPoint>()
    private var pauseFastSince: Long? = null
    private var pauseFastLastTime: Long? = null
    private var pauseFastStart: RawPoint? = null

    /** True while in a manual pause that can still auto-resume near the pause spot. */
    val canAutoResume: Boolean get() = manualPause && pauseAnchor != null && !displacedDuringPause

    /** Enter manual pause: remember where we stopped so walking off from here can auto-resume. */
    fun pause() {
        val anchorPoint = anchor ?: lastGood
        manualPause = true
        pauseAnchor = anchorPoint
        displacedDuringPause = anchorPoint == null
        pauseMovedSent = false
        resumeCandidates.clear()
        pauseFastSince = null
        pauseFastLastTime = null
        pauseFastStart = null
        candidates.clear()
        fastSince = null
        fastPoints.clear()
        previousRaw = null
    }

    /** After a manual pause, or when the user resumes after a vehicle: start fresh. */
    fun newSegment() {
        anchor = null
        lastGood = null
        candidates.clear()
        previousRaw = null
        fastSince = null
        fastPoints.clear()
        inVehicle = false
        slowSince = null
        walkingAgainSent = false
        manualPause = false
        pauseAnchor = null
        displacedDuringPause = false
        pauseMovedSent = false
        resumeCandidates.clear()
        pauseFastSince = null
        pauseFastLastTime = null
        pauseFastStart = null
    }

    fun add(p: RawPoint): FilterResult {
        if (manualPause) return handleManualPause(p)

        val accuracy = p.accuracy
        if (inVehicle) {
            if (accuracy == null || accuracy > config.maxAccuracyM) return FilterResult(Flag.Vehicle)
            val speedKmh = speedKmh(p)
            previousRaw = p
            return checkWalkingAgain(p, speedKmh)
        }

        if (accuracy == null || accuracy > config.maxAccuracyM) return FilterResult(Flag.Outlier)

        val speedKmh = speedKmh(p)
        previousRaw = p

        checkVehicleStart(p, speedKmh)?.let { return it }

        val anchor = anchor
        if (anchor == null) {
            if (accuracy > config.startAccuracyM) return FilterResult(Flag.Outlier)
            this.anchor = p
            lastGood = p
            return FilterResult(Flag.Valid, newSegment = true, drawn = listOf(p))
        }

        val good = lastGood ?: anchor
        if (candidates.isNotEmpty() || p.time - good.time >= config.gapMs) return recover(p)

        // Jump filter: apparent speed from the last good point.
        if (kmh(distance(good, p), p.time - good.time) > config.jumpSpeedKmh) return FilterResult(Flag.Outlier)
        lastGood = p
        return countStep(anchor, p, accuracy, Flag.Valid)
    }

    /**
     * Counts the step from [anchor] to [p] once it is clearly more than GPS wander or noise.
     * Measuring between points a few metres apart also keeps noise from adding distance.
     */
    private fun countStep(anchor: RawPoint, p: RawPoint, accuracy: Float, flag: Flag): FilterResult {
        val step = distance(anchor, p)
        if (step <= maxOf(accuracy * config.stepAccuracyFactor, config.minStepM)) return FilterResult(flag)
        this.anchor = p
        return FilterResult(flag, distanceM = step, drawn = listOf(p))
    }

    /** After a signal loss: wait for [FilterConfig.recoveryPoints] consistent points. */
    private fun recover(p: RawPoint): FilterResult {
        val last = candidates.lastOrNull()
        if (last != null && kmh(distance(last, p), p.time - last.time) > config.jumpSpeedKmh) {
            candidates.clear() // Not consistent: start counting again from this point.
        }
        candidates += p
        if (candidates.size < config.recoveryPoints) return FilterResult(Flag.Outlier)

        // Confirmed. Bridge from the last counted point to the first candidate.
        val before = anchor!!
        val first = candidates.first()
        val bridge = distance(before, first)
        val plausible = kmh(bridge, first.time - before.time) <= config.bridgeSpeedKmh
        var total = if (plausible) bridge else 0.0
        val relabel = mutableListOf<Pair<RawPoint, Flag>>()
        relabel += first to (if (plausible) Flag.Estimated else Flag.Valid)
        var prev = first
        for (c in candidates.drop(1).dropLast(1)) {
            total += distance(prev, c)
            relabel += c to Flag.Valid
            prev = c
        }
        total += distance(prev, p)
        val drawn = candidates.toList()
        candidates.clear()
        anchor = p
        lastGood = p
        return FilterResult(
            flag = Flag.Valid,
            distanceM = total,
            relabel = relabel,
            newSegment = !plausible,
            drawn = drawn,
        )
    }

    /**
     * Watches low-frequency GPS updates during a manual pause:
     * - Resumes automatically if the user starts walking steadily near [pauseAnchor].
     * - Disables auto-resume (and notifies once) if the user leaves by car/bus/train or moves far away.
     */
    private fun handleManualPause(p: RawPoint): FilterResult {
        val pauseAnchor = pauseAnchor
        if (pauseAnchor == null || displacedDuringPause) return FilterResult(Flag.Outlier)

        val accuracy = p.accuracy ?: return FilterResult(Flag.Outlier)
        if (accuracy > config.maxAccuracyM) return FilterResult(Flag.Outlier)

        val speedKmh = speedKmh(p)
        previousRaw = p

        // Far away from the pause spot (e.g. left by car/train while signal was lost).
        if (distance(pauseAnchor, p) > config.autoResumeMaxDistanceM) {
            return markDisplacedDuringPause()
        }

        // Sustained vehicle speed during pause: do not auto-resume.
        if (speedKmh != null && speedKmh > config.vehicleSpeedKmh) {
            resumeCandidates.clear()
            val prevFast = pauseFastLastTime
            if (prevFast != null && p.time - prevFast > config.pauseMaxStepGapMs) {
                pauseFastSince = null
                pauseFastStart = null
            }
            val start = pauseFastStart ?: p.also {
                pauseFastStart = it
                pauseFastSince = p.time
            }
            pauseFastLastTime = p.time
            val since = pauseFastSince ?: p.time
            if (p.time - since >= config.vehicleMinMs && distance(start, p) >= config.vehicleMinDistanceM) {
                return markDisplacedDuringPause()
            }
            return FilterResult(Flag.Outlier)
        } else {
            pauseFastSince = null
            pauseFastLastTime = null
            pauseFastStart = null
        }

        val dopplerKmh = p.speed?.let { it * 3.6 }
        if (dopplerKmh != null && dopplerKmh > config.walkingSpeedKmh) {
            resumeCandidates.clear()
            return FilterResult(Flag.Outlier)
        }

        val last = resumeCandidates.lastOrNull()
        if (last == null) {
            resumeCandidates += p
            return FilterResult(Flag.Outlier)
        }

        val dt = p.time - last.time
        if (dt <= 0) return FilterResult(Flag.Outlier)
        if (dt > config.pauseMaxStepGapMs) {
            resumeCandidates.clear()
            resumeCandidates += p
            return FilterResult(Flag.Outlier)
        }

        val step = distance(last, p)
        if (step < config.minStepM) {
            if (dt >= config.pauseStationaryResetMs) {
                resumeCandidates.clear()
                resumeCandidates += p
            }
            return FilterResult(Flag.Outlier)
        }

        val segKmh = kmh(step, dt)
        if (segKmh < config.autoResumeMinSpeedKmh || segKmh > config.walkingSpeedKmh) {
            resumeCandidates.clear()
            resumeCandidates += p
            return FilterResult(Flag.Outlier)
        }

        resumeCandidates += p
        val first = resumeCandidates.first()
        val requiredWalk = maxOf(config.autoResumeMinWalkM, accuracy * 2.0)
        if (resumeCandidates.size < config.autoResumePoints || distance(first, p) < requiredWalk) {
            return FilterResult(Flag.Outlier)
        }

        // Confirmed walking near the pause spot: auto-resume in a new segment.
        val drawn = resumeCandidates.toList()
        var total = 0.0
        for (i in 1 until drawn.size) total += distance(drawn[i - 1], drawn[i])
        manualPause = false
        this.pauseAnchor = null
        displacedDuringPause = false
        pauseMovedSent = false
        resumeCandidates.clear()
        pauseFastSince = null
        pauseFastLastTime = null
        pauseFastStart = null
        anchor = p
        lastGood = p
        return FilterResult(
            flag = Flag.Valid,
            distanceM = total,
            newSegment = true,
            drawn = drawn,
            event = FilterEvent.AutoResumed,
        )
    }

    private fun markDisplacedDuringPause(): FilterResult {
        displacedDuringPause = true
        resumeCandidates.clear()
        pauseFastSince = null
        pauseFastLastTime = null
        pauseFastStart = null
        val event = if (!pauseMovedSent) {
            pauseMovedSent = true
            FilterEvent.PauseMovedAway
        } else {
            null
        }
        return FilterResult(Flag.Outlier, event = event)
    }

    /** Vehicle detection on accurate GPS points: requires sustained speed AND real displacement. */
    private fun checkVehicleStart(p: RawPoint, speedKmh: Double?): FilterResult? {
        if (speedKmh != null && speedKmh > config.vehicleSpeedKmh) {
            if (fastPoints.isNotEmpty() && p.time - fastPoints.last().time >= config.gapMs) {
                fastSince = null
                fastPoints.clear()
            }
            val since = fastSince ?: p.time.also { fastSince = it }
            fastPoints += p
            if (p.time - since >= config.vehicleMinMs &&
                distance(fastPoints.first(), p) >= config.vehicleMinDistanceM
            ) {
                inVehicle = true
                slowSince = null
                walkingAgainSent = false
                val relabel = fastPoints.dropLast(1).map { it to Flag.Vehicle }
                fastPoints.clear()
                return FilterResult(Flag.Vehicle, relabel = relabel, event = FilterEvent.VehicleDetected)
            }
        } else {
            fastSince = null
            fastPoints.clear()
        }
        return null
    }

    /** While in a vehicle: nothing counts until the user resumes (newSegment()). */
    private fun checkWalkingAgain(p: RawPoint, speedKmh: Double?): FilterResult {
        if (speedKmh != null && speedKmh < config.walkingSpeedKmh) {
            val since = slowSince ?: p.time.also { slowSince = it }
            if (!walkingAgainSent && p.time - since >= config.walkingAgainMs) {
                walkingAgainSent = true
                return FilterResult(Flag.Vehicle, event = FilterEvent.WalkingAgain)
            }
        } else {
            slowSince = null
        }
        return FilterResult(Flag.Vehicle)
    }

    /** GPS speed, or the apparent speed from the previous raw point if unknown. */
    private fun speedKmh(p: RawPoint): Double? {
        p.speed?.let { return it * 3.6 }
        val prev = previousRaw ?: return null
        val dt = p.time - prev.time
        return if (dt > 0) kmh(distance(prev, p), dt) else null
    }

    companion object {
        private const val EARTH_RADIUS_M = 6_371_008.8

        fun kmh(meters: Double, millis: Long): Double =
            if (millis <= 0) Double.POSITIVE_INFINITY else meters / (millis / 1000.0) * 3.6

        /** Great-circle distance in metres. */
        fun distance(a: RawPoint, b: RawPoint): Double {
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2).let { it * it } +
                cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).let { it * it }
            return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }
    }
}
