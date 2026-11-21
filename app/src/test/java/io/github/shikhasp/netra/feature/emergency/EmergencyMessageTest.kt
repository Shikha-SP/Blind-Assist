package io.github.shikhasp.netra.feature.emergency

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyMessageTest {

    @Test
    fun `includes a map link, accuracy and the nearby place`() {
        val text = EmergencyMessage.build(lat = 27.719234, lon = 85.331156, accuracyMeters = 14.6f, nearby = "Naxal")
        assertEquals(
            "Netra emergency: I need help. I'm near Naxal. My location: " +
                "https://maps.google.com/?q=27.71923,85.33116 (accurate to about 15 m). Sent automatically by Netra.",
            text,
        )
    }

    @Test
    fun `asks for a call when there is no location`() {
        val text = EmergencyMessage.build(lat = null, lon = null, accuracyMeters = null, nearby = null)
        assertTrue(text.contains("couldn't get my location"))
        assertTrue(text.contains("call me"))
    }
}
