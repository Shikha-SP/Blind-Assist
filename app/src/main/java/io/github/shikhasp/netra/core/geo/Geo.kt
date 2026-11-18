package io.github.shikhasp.netra.core.geo

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geodesic helpers for pedestrian navigation.
 *
 * Pure math with no Android dependency so every one of these is unit-testable
 * on the JVM; `android.location.Location.distanceBetween` is only used for the
 * one case where its extra precision over long distances actually matters.
 *
 * Over the distances a walking route deals with (metres to a few kilometres) a
 * local equirectangular projection is accurate to well under a metre, and it is
 * far cheaper than haversine — which matters because off-route detection runs
 * against every segment of the route on every GPS fix.
 */
object Geo {

    private const val EARTH_RADIUS_M = 6_371_008.8
    private const val DEG_TO_RAD = Math.PI / 180.0
    private const val RAD_TO_DEG = 180.0 / Math.PI

    /** Great-circle distance in metres. */
    fun distance(a: LatLon, b: LatLon): Double {
        val (dx, dy) = localOffset(a, b)
        return hypot(dx, dy)
    }

    /**
     * Metres east and north of [origin] that [point] lies.
     *
     * Longitude degrees shrink with latitude, so the east component is scaled by
     * cos(latitude) — without that, east/west errors are overstated by ~10% in
     * Kathmandu and by far more at higher latitudes.
     */
    private fun localOffset(origin: LatLon, point: LatLon): Pair<Double, Double> {
        val meanLat = (origin.lat + point.lat) / 2.0 * DEG_TO_RAD
        val dx = (point.lon - origin.lon) * DEG_TO_RAD * cos(meanLat) * EARTH_RADIUS_M
        val dy = (point.lat - origin.lat) * DEG_TO_RAD * EARTH_RADIUS_M
        return dx to dy
    }

    /**
     * Initial bearing from [from] to [to], in degrees clockwise from true north.
     */
    fun bearing(from: LatLon, to: LatLon): Double {
        val lat1 = from.lat * DEG_TO_RAD
        val lat2 = to.lat * DEG_TO_RAD
        val dLon = (to.lon - from.lon) * DEG_TO_RAD
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (atan2(y, x) * RAD_TO_DEG + 360.0) % 360.0
    }

    /** Signed difference between two bearings, in (-180, 180]. */
    fun bearingDelta(from: Double, to: Double): Double {
        var delta = (to - from) % 360.0
        if (delta > 180.0) delta -= 360.0
        if (delta <= -180.0) delta += 360.0
        return delta
    }

    /**
     * Shortest distance in metres from [point] to the segment [a]–[b].
     *
     * Returns the distance to whichever endpoint is nearer when the
     * perpendicular foot falls outside the segment, which is what makes this
     * usable for "am I still on the road" rather than "am I near this line".
     */
    fun distanceToSegment(point: LatLon, a: LatLon, b: LatLon): Double {
        val (px, py) = localOffset(a, point)
        val (bx, by) = localOffset(a, b)

        val segmentLengthSq = bx * bx + by * by
        if (segmentLengthSq < 1e-9) return hypot(px, py) // a and b coincide

        // Projection of a->point onto a->b, clamped to the segment.
        val t = ((px * bx + py * by) / segmentLengthSq).coerceIn(0.0, 1.0)
        return hypot(px - t * bx, py - t * by)
    }

    /**
     * Shortest distance in metres from [point] to a polyline.
     *
     * Returns [Double.MAX_VALUE] for an empty line so callers treat "no
     * geometry" as "cannot judge", never as "perfectly on route".
     */
    fun distanceToPath(point: LatLon, path: List<LatLon>): Double {
        if (path.isEmpty()) return Double.MAX_VALUE
        if (path.size == 1) return distance(point, path[0])
        var best = Double.MAX_VALUE
        for (i in 0 until path.size - 1) {
            val d = distanceToSegment(point, path[i], path[i + 1])
            if (d < best) best = d
            // Nothing can beat being on the line, so stop early.
            if (best < 0.5) break
        }
        return best
    }

    /**
     * Index of the polyline vertex closest to [point]. Used to work out how much
     * of the route is actually left rather than summing whole remaining steps.
     */
    fun nearestIndex(point: LatLon, path: List<LatLon>): Int {
        if (path.isEmpty()) return -1
        var bestIdx = 0
        var best = Double.MAX_VALUE
        for (i in path.indices) {
            val d = distance(point, path[i])
            if (d < best) {
                best = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    /** Length in metres of a polyline from [fromIndex] to the end. */
    fun pathLength(path: List<LatLon>, fromIndex: Int = 0): Double {
        if (path.size < 2) return 0.0
        var total = 0.0
        for (i in fromIndex.coerceAtLeast(0) until path.size - 1) {
            total += distance(path[i], path[i + 1])
        }
        return total
    }

    /**
     * Turns a bearing difference into words a walker can act on without seeing
     * a screen.
     *
     * The wording is deliberately coarse: GPS-derived and compass-derived
     * headings on a phone are routinely 20–30 degrees out, so promising more
     * precision than "on your right" would be actively misleading.
     */
    fun relativeDirection(delta: Double): String {
        val d = ((delta + 540.0) % 360.0) - 180.0
        return when {
            abs(d) <= 25 -> "straight ahead"
            abs(d) >= 155 -> "behind you"
            d > 115 -> "sharply right"
            d > 65 -> "on your right"
            d > 25 -> "slightly right"
            d < -115 -> "sharply left"
            d < -65 -> "on your left"
            else -> "slightly left"
        }
    }

    /**
     * Clock-face bearing ("at two o'clock"), which many orientation-and-mobility
     * programmes teach and which blind walkers often find more precise than
     * left/right.
     */
    fun clockDirection(delta: Double): String {
        val normalized = ((delta % 360.0) + 360.0) % 360.0
        var hour = (normalized / 30.0).roundToInt()
        if (hour == 0) hour = 12
        return "$hour o'clock"
    }

    /** Eight-point compass name, for describing which way the user is facing. */
    fun compassPoint(bearing: Double): String {
        val normalized = ((bearing % 360.0) + 360.0) % 360.0
        val names = listOf(
            "north",
            "north-east",
            "east",
            "south-east",
            "south",
            "south-west",
            "west",
            "north-west"
        )
        return names[(((normalized + 22.5) % 360.0) / 45.0).toInt()]
    }

    /** Root-mean-square, used to combine accuracy estimates. */
    internal fun rms(a: Float, b: Float): Float = sqrt((a * a + b * b) / 2f)
}
