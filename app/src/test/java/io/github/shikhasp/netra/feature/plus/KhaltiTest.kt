package io.github.shikhasp.netra.feature.plus

import io.github.shikhasp.netra.feature.plus.Khalti.Status
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KhaltiTest {

    @Test
    fun `the start request has what Khalti requires`() {
        val body = JSONObject(Khalti.initiateBody(19_900, "netra-plus-1", "Netra Plus, 30 days"))
        assertEquals(Khalti.RETURN_URL, body.getString("return_url"))
        assertEquals(Khalti.WEBSITE_URL, body.getString("website_url"))
        assertEquals(19_900, body.getInt("amount"))
        assertEquals("netra-plus-1", body.getString("purchase_order_id"))
        assertEquals("Netra Plus, 30 days", body.getString("purchase_order_name"))
    }

    @Test
    fun `a started payment gives its id and page`() {
        val started = Khalti.parseStarted(
            """{"pidx":"bZQLD9wRVWo4CdESSfuSsB","payment_url":"https://test-pay.khalti.com/?pidx=bZQLD9wRVWo4CdESSfuSsB",""" +
                """"expires_at":"2026-12-10T16:00:00+05:45","expires_in":1800}"""
        )
        assertEquals("bZQLD9wRVWo4CdESSfuSsB", started?.pidx)
        assertEquals("https://test-pay.khalti.com/?pidx=bZQLD9wRVWo4CdESSfuSsB", started?.paymentUrl)
    }

    @Test
    fun `an error reply is not a started payment`() {
        assertNull(Khalti.parseStarted("""{"detail":"Invalid token.","status_code":401}"""))
        assertNull(Khalti.parseStarted("not json"))
        assertEquals("Invalid token.", Khalti.errorReason("""{"detail":"Invalid token.","status_code":401}"""))
        assertEquals(
            "Amount should be greater than Rs. 10, that is 1000 paisa.",
            Khalti.errorReason("""{"amount":["Amount should be greater than Rs. 10, that is 1000 paisa."],"error_key":"validation_error"}""")
        )
    }

    @Test
    fun `lookup statuses`() {
        val paid = Khalti.parseLookup(
            """{"pidx":"x","total_amount":19900,"status":"Completed","transaction_id":"GFq9PFS7b2iYvL8Lir9oXe","fee":0,"refunded":false}"""
        )
        assertEquals(Status.COMPLETED, paid?.status)
        assertEquals("GFq9PFS7b2iYvL8Lir9oXe", paid?.transactionId)
        assertEquals(19_900, paid?.amountPaisa)

        val open = Khalti.parseLookup("""{"pidx":"x","total_amount":19900,"status":"Initiated","transaction_id":null}""")
        assertEquals(Status.PENDING, open?.status)
        assertNull(open?.transactionId)

        assertEquals(Status.CANCELED, Khalti.status("User canceled"))
        assertEquals(Status.EXPIRED, Khalti.status("Expired"))
        assertEquals(Status.REFUNDED, Khalti.status("Partially Refunded"))
        assertEquals(Status.UNKNOWN, Khalti.status(null))
    }

    @Test
    fun `the return address is read`() {
        val back = Khalti.parseReturn(
            Khalti.RETURN_URL + "?pidx=bZQLD9wRVWo4CdESSfuSsB&transaction_id=GFq9&tidx=GFq9&amount=19900" +
                "&mobile=98XXXXX001&purchase_order_id=netra-plus-1&purchase_order_name=Netra%20Plus&status=Completed"
        )
        assertEquals("bZQLD9wRVWo4CdESSfuSsB", back?.pidx)
        assertEquals(Status.COMPLETED, back?.status)
        assertEquals(Status.CANCELED, Khalti.parseReturn(Khalti.RETURN_URL + "?pidx=a&status=User%20canceled")?.status)
        assertNull(Khalti.parseReturn("https://test-pay.khalti.com/?pidx=a"))
    }
}
