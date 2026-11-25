package io.github.shikhasp.netra.feature.whereami

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NominatimReverseTest {
    @Test
    fun `reads the place, its street and the neighbourhood`() {
        // Trimmed from a real answer for a point in Lazimpat.
        val json = """
            {"lat": "27.7149693", "lon": "85.3250087", "category": "amenity", "type": "bank",
             "name": "Sanima Bank Limited", "namedetails": {"name": "Sanima Bank Limited"},
             "address": {"amenity": "Sanima Bank Limited", "road": "Sama Marga", "neighbourhood": "Narayan Chaur",
                         "city_district": "Kathmandu-01", "city": "Kathmandu Metropolitan City"}}
        """.trimIndent()
        val found = NominatimReverse.parse(json)!!
        assertEquals("Sanima Bank Limited", found.place?.name)
        assertEquals("Sama Marga", found.road)
        assertEquals("Narayan Chaur", found.area)
    }

    @Test
    fun `a road is the street, not a landmark`() {
        val json = """
            {"lat": "27.71", "lon": "85.32", "category": "highway", "type": "primary", "name": "Lazimpat Road",
             "address": {"suburb": "Lazimpat"}}
        """.trimIndent()
        val found = NominatimReverse.parse(json)!!
        assertNull(found.place)
        assertEquals("Lazimpat Road", found.road)
        assertEquals("Lazimpat", found.area)
    }

    @Test
    fun `Devanagari-only names are left out`() {
        val json = """
            {"lat": "27.71", "lon": "85.32", "category": "amenity", "type": "place_of_worship", "name": "मन्दिर",
             "address": {"road": "समा मार्ग", "neighbourhood": "Narayan Chaur"}}
        """.trimIndent()
        val found = NominatimReverse.parse(json)!!
        assertNull(found.place)
        assertNull(found.road)
        assertEquals("Narayan Chaur", found.area)
    }

    @Test
    fun `nothing there`() {
        assertNull(NominatimReverse.parse("""{"error": "Unable to geocode"}"""))
    }
}
