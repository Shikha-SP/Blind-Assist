package io.github.shikhasp.netra.feature.whereami

import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.core.speech.SpokenUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhereAmIAnswerTest {
    private val here = LatLon(27.7150, 85.3250)

    // Roughly metres to degrees at Kathmandu's latitude.
    private fun north(m: Double) = m / 111_320.0
    private fun east(m: Double) = m / 98_550.0
    private fun at(northM: Double, eastM: Double) = LatLon(here.lat + north(northM), here.lon + east(eastM))

    /** A road running east-west, [northM] metres north of the user. */
    private fun eastWestRoad(name: String, northM: Double) = Road(name, listOf(at(northM, -200.0), at(northM, 200.0)))

    /** A road running north-south, [eastM] metres east of the user. */
    private fun northSouthRoad(name: String, eastM: Double) = Road(name, listOf(at(-200.0, eastM), at(200.0, eastM)))

    private val naxal = Landmark("Naxal", at(300.0, 0.0))

    private fun describe(surroundings: Surroundings, accuracy: Float? = 8f, facing: Double? = 0.0) = WhereAmIAnswer.describe(here, accuracy, facing, surroundings, SpokenUnits::formatDistance)

    @Test
    fun `names the street, the area, the way you face and the nearest landmark`() {
        val answer = describe(
            Surroundings(
                roads = listOf(eastWestRoad("Lazimpat Road", 8.0)),
                landmarks = listOf(Landmark("Hotel Shanker", at(0.0, 30.0))),
                areas = listOf(naxal)
            )
        )
        assertEquals(
            "You're on Lazimpat Road, in Naxal, facing north. Hotel Shanker is 30 meters away, on your right. " +
                "Accurate to within about 10 meters.",
            answer
        )
    }

    @Test
    fun `two roads close by is a corner`() {
        val answer = describe(
            Surroundings(
                roads = listOf(eastWestRoad("Lazimpat Road", 6.0), northSouthRoad("Naxal Marg", -10.0)),
                landmarks = emptyList(),
                areas = emptyList()
            )
        )
        assertTrue(answer, answer.startsWith("You're at the corner of Lazimpat Road and Naxal Marg"))
    }

    @Test
    fun `a street split into several pieces on the map is named once`() {
        val answer = describe(
            Surroundings(
                roads = listOf(eastWestRoad("Lazimpat Road", 8.0), eastWestRoad("Lazimpat Road", 9.0)),
                landmarks = emptyList(),
                areas = emptyList()
            )
        )
        assertTrue(answer, answer.startsWith("You're on Lazimpat Road"))
        assertFalse(answer, answer.contains("corner"))
    }

    @Test
    fun `without a compass directions are compass points`() {
        val answer = describe(
            Surroundings(emptyList(), listOf(Landmark("Bhatbhateni", at(40.0, 0.0))), listOf(naxal)),
            facing = null
        )
        assertTrue(answer, answer.contains("Bhatbhateni is 40 meters away, to the north."))
        assertFalse(answer, answer.contains("facing"))
    }

    @Test
    fun `standing next to a landmark says so`() {
        val answer = describe(Surroundings(emptyList(), listOf(Landmark("Nabil Bank", at(3.0, 0.0))), emptyList()))
        assertTrue(answer, answer.contains("You're right by Nabil Bank."))
    }

    @Test
    fun `without road shapes the address's street and neighbourhood are used`() {
        val answer = WhereAmIAnswer.describe(
            here,
            8f,
            0.0,
            Surroundings(emptyList(), listOf(Landmark("Sanima Bank Limited", at(2.0, 0.0))), listOf(naxal)),
            SpokenUnits::formatDistance,
            knownRoad = "Sama Marga",
            knownArea = "Narayan Chaur"
        )
        assertEquals(
            "You're near Sama Marga, in Narayan Chaur, facing north. You're right by Sanima Bank Limited. " +
                "Accurate to within about 10 meters.",
            answer
        )
    }

    @Test
    fun `standing at a saved place says so first`() {
        val answer = WhereAmIAnswer.describe(
            here,
            8f,
            0.0,
            Surroundings(listOf(eastWestRoad("Lazimpat Road", 8.0)), emptyList(), listOf(naxal)),
            SpokenUnits::formatDistance,
            saved = listOf(Landmark("Home", at(5.0, 5.0)), Landmark("Office", at(2000.0, 0.0)))
        )
        assertTrue(answer, answer.startsWith("You're at Home. You're on Lazimpat Road"))
    }

    @Test
    fun `a saved place close by is mentioned with its direction`() {
        val answer = WhereAmIAnswer.describe(
            here,
            8f,
            0.0,
            Surroundings(listOf(eastWestRoad("Lazimpat Road", 8.0)), emptyList(), emptyList()),
            SpokenUnits::formatDistance,
            saved = listOf(Landmark("Home", at(0.0, -120.0)))
        )
        assertTrue(answer, answer.contains("Your saved place Home is 120 meters away, on your left."))
        assertFalse(answer, answer.contains("You're at Home"))
    }

    @Test
    fun `a weak fix is admitted`() {
        val answer = describe(Surroundings(listOf(eastWestRoad("Lazimpat Road", 8.0)), emptyList(), emptyList()), accuracy = 60f)
        assertTrue(answer, answer.contains("GPS signal is weak"))
    }

    @Test
    fun `nothing on the map near by`() {
        val answer = describe(Surroundings(emptyList(), emptyList(), emptyList()), facing = null)
        assertTrue(answer, answer.startsWith("I couldn't find a street name on the map here."))
    }
}
