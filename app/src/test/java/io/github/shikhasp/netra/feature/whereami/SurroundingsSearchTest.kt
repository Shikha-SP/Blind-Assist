package io.github.shikhasp.netra.feature.whereami

import org.junit.Assert.assertEquals
import org.junit.Test

class SurroundingsSearchTest {
    @Test
    fun `splits an Overpass response into roads, landmarks and areas`() {
        val json = """
            {"elements": [
              {"type": "way", "id": 1, "tags": {"highway": "secondary", "name": "Lazimpat Road"},
               "geometry": [{"lat": 27.715, "lon": 85.324}, {"lat": 27.716, "lon": 85.324}]},
              {"type": "node", "id": 2, "lat": 27.7151, "lon": 85.3251, "tags": {"shop": "supermarket", "name": "Bhatbhateni"}},
              {"type": "way", "id": 3, "center": {"lat": 27.7152, "lon": 85.3252},
               "tags": {"building": "yes", "name": "नेपाल बैंक", "name:en": "Nepal Bank"}},
              {"type": "node", "id": 4, "lat": 27.7153, "lon": 85.3253, "tags": {"amenity": "place_of_worship", "name": "मन्दिर"}},
              {"type": "node", "id": 5, "lat": 27.718, "lon": 85.327, "tags": {"place": "suburb", "name": "Naxal"}}
            ]}
        """.trimIndent()
        val s = SurroundingsSearch.parse(json)
        assertEquals(listOf("Lazimpat Road"), s.roads.map { it.name })
        assertEquals(2, s.roads.first().path.size)
        // The Devanagari-only temple name is skipped: an English voice can't read it.
        assertEquals(listOf("Bhatbhateni", "Nepal Bank"), s.landmarks.map { it.name })
        assertEquals(listOf("Naxal"), s.areas.map { it.name })
    }
}
