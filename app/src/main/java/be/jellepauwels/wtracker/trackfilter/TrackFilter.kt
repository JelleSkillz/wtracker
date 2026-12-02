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
)

/** Whether a point counts. Same meaning as the flag stored per track point. */
enum class Flag { Valid, Outlier, Estimated, Vehicle }

enum class FilterEvent {
    /** Faster than walking for a while: pause the recording and ask Stop / Resume. */
    VehicleDetected,

    /** Back at walking pace after a vehicle: ask whether to resume. */
    WalkingAgain,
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

    val isInVehicle: Boolean get() = inVehicle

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
    }

    fun add(p: RawPoint): FilterResult {
        val speedKmh = speedKmh(p)
        previousRaw = p

        vehicleCheck(p, speedKmh)?.let { return it }

        val accuracy = p.accuracy ?: return FilterResult(Flag.Outlier)
        if (accuracy > config.maxAccuracyM) return FilterResult(Flag.Outlier)

        val anchor = anchor
        if (anchor == null) {
            if (accuracy > config.startAccuracyM) return FilterResult(Flag.Outlier)
            this.anchor = p
            lastGood = p
            return FilterResult(Flag.Valid, newSegment = true, drawn = listOf(p))
        }

        val good = lastGood ?: anchor
        if (candidates.isNotEmpty() || p.time - good.time >= config.gapMs) return recover(p, accuracy)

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
    private fun recover(p: RawPoint, accuracy: Float): FilterResult {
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

    /** Vehicle detection on the GPS speed. Returns a result while in a vehicle. */
    private fun vehicleCheck(p: RawPoint, speedKmh: Double?): FilterResult? {
        if (!inVehicle) {
            if (speedKmh != null && speedKmh > config.vehicleSpeedKmh) {
                val since = fastSince ?: p.time.also { fastSince = it }
                fastPoints += p
                if (p.time - since >= config.vehicleMinMs) {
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
        // In a vehicle: nothing counts until the user resumes (newSegment()).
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
            return 2 * EARTH_RADIUS_M * asin(sqrt(h))
        }
    }
}
