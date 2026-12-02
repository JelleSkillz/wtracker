package be.jellepauwels.wtracker.trackfilter

import kotlin.math.cos
import kotlin.random.Random

/** Builds synthetic GPS tracks for the tests: one point per second, walking east from Brasschaat. */
class TestTrack(seed: Int = 1) {
    private val random = Random(seed)
    val points = mutableListOf<RawPoint>()
    var time = 0L
        private set
    /** Real position, metres east of the start. */
    var east = 0.0
        private set

    private val lat0 = 51.29
    private val lon0 = 4.49

    /** Walk (or drive) [seconds] at [speedMs], with position noise up to [noiseM]. */
    fun move(seconds: Int, speedMs: Double, accuracy: Float = 5f, noiseM: Double = 0.0, reportSpeed: Boolean = true) {
        repeat(seconds) {
            time += 1000
            east += speedMs
            add(accuracy, noiseM, if (reportSpeed) speedMs.toFloat() else null)
        }
    }

    /** Stand still for [seconds]: GPS speed 0, position wanders up to [noiseM]. */
    fun stand(seconds: Int, accuracy: Float = 5f, noiseM: Double = 3.0) = move(seconds, 0.0, accuracy, noiseM)

    /** No GPS points for [seconds] while still moving at [speedMs] (tunnel, building). */
    fun noSignal(seconds: Int, speedMs: Double) {
        time += seconds * 1000L
        east += seconds * speedMs
    }

    /** [seconds] of points [offsetM] off the real path, with a reported speed of 25 km/h, while walking on. */
    fun glitch(seconds: Int, offsetM: Double) {
        repeat(seconds) {
            time += 1000
            east += 1.4
            points += point(east + offsetM, offsetM, 8f, 7f)
        }
    }

    /** One false point [metres] away from the real position. */
    fun falsePoint(metres: Double, accuracy: Float = 10f) {
        time += 1000
        points += point(east + metres, 0.0, accuracy, 0f)
    }

    private fun add(accuracy: Float, noiseM: Double, speed: Float?) {
        val dx = if (noiseM > 0) random.nextDouble(-noiseM, noiseM) else 0.0
        val dy = if (noiseM > 0) random.nextDouble(-noiseM, noiseM) else 0.0
        points += point(east + dx, dy, accuracy, speed)
    }

    private fun point(eastM: Double, northM: Double, accuracy: Float, speed: Float?) = RawPoint(
        time = time,
        lat = lat0 + northM / 111_195.0,
        lon = lon0 + eastM / (111_195.0 * cos(Math.toRadians(lat0))),
        accuracy = accuracy,
        speed = speed,
        id = points.size.toLong(),
    )
}

/** Runs [points] through a filter; resumes after a vehicle like the user tapping "Resume". */
fun runFilter(points: List<RawPoint>, resumeWhenWalking: Boolean = true): Run {
    val filter = TrackFilter()
    val run = Run()
    for (p in points) {
        val r = filter.add(p)
        run.distance += r.distanceM
        run.flags[p.id] = r.flag
        r.relabel.forEach { (q, f) -> run.flags[q.id] = f }
        r.event?.let { run.events += it }
        if (r.event == FilterEvent.WalkingAgain && resumeWhenWalking) filter.newSegment()
    }
    return run
}

class Run {
    var distance = 0.0
    val flags = mutableMapOf<Long, Flag>()
    val events = mutableListOf<FilterEvent>()
}
