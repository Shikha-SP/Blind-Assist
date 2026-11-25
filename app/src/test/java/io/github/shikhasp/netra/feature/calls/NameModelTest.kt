package io.github.shikhasp.netra.feature.calls

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app must run the model exactly as Python trained it. The vectors are
 * written by ml/name_matching/train.py from the Python code.
 */
class NameModelTest {
    private val vectors: JSONObject by lazy {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("name_model_vectors.json")) {
            "name_model_vectors.json missing: run ml/name_matching/train.py"
        }
        JSONObject(stream.bufferedReader().use { it.readText() })
    }

    @Test
    fun `features match the Python ones`() {
        val rows = vectors.getJSONArray("features")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val expected = row.getJSONArray("features")
            val actual = NameFeatures.of(row.getString("heard"), row.getString("name"))
            assertEquals(NameFeatures.COUNT, actual.size)
            for (j in actual.indices) {
                assertEquals("${row.getString("heard")}/${row.getString("name")} feature $j", expected.getDouble(j), actual[j], 1e-12)
            }
        }
    }

    @Test
    fun `probabilities match the Python model`() {
        val rows = vectors.getJSONArray("features")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val actual = NameModel.probability(row.getString("heard"), row.getString("name"))
            assertEquals(row.getString("heard"), row.getDouble("probability"), actual, 1e-9)
        }
    }

    @Test
    fun `contact scores match the Python matcher`() {
        val rows = vectors.getJSONArray("contacts")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val heard = row.getJSONArray("heard").let { a -> List(a.length()) { a.getString(it) } }
            val actual = ContactMatcher.contactScore(heard, row.getString("contact"), NameModel::probability)
            assertEquals("$heard/${row.getString("contact")}", row.getDouble("score"), actual, 1e-9)
            val exact = ContactMatcher.isExact(heard, row.getString("contact"))
            assertEquals("$heard/${row.getString("contact")} exact", row.getBoolean("exact"), exact)
        }
    }

    @Test
    fun `misheard names score high and other words low`() {
        assertTrue(NameModel.probability("viru", "biru") > 0.9)
        assertTrue(NameModel.probability("geeta", "gita") > 0.9)
        assertTrue(NameModel.probability("battery", "biru") < 0.1)
        assertTrue(NameModel.probability("sita", "gita") < 0.1)
    }
}
