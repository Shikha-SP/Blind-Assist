package io.github.shikhasp.netra.feature.plus

import org.json.JSONException
import org.json.JSONObject

/**
 * The parts of Khalti's ePayment API (docs.khalti.com/khalti-epayment) that
 * Netra uses to take payment for Netra Plus, without any networking, so they
 * are tested on the JVM. See [KhaltiClient] for the calls themselves.
 *
 * The flow: Netra asks Khalti to start a payment and gets back a `pidx` and
 * a page to open. The user pays on Khalti's page, which then goes to
 * [RETURN_URL]; Netra catches that before it loads, and asks Khalti for the
 * payment's status by `pidx` to be sure, since the address alone could be
 * made up.
 */
object Khalti {

    /** Where Khalti's page goes when it is done. Never actually loaded: the checkout screen stops there. */
    const val RETURN_URL = "https://netra.app/khalti/return"

    /** The merchant's website, which Khalti requires. */
    const val WEBSITE_URL = "https://github.com/Shikha-SP/Blind-Assist"

    /** Khalti's sandbox, where test accounts pay with pretend money. */
    const val SANDBOX_URL = "https://dev.khalti.com/api/v2/"

    /** Netra Plus for a month, in paisa. */
    const val PLUS_PRICE_PAISA = 19_900

    /** The sandbox's test wallet, to tell the user when paying in test mode. */
    const val TEST_ID = "9800000001"
    const val TEST_MPIN = "1111"
    const val TEST_OTP = "987654"

    fun initiateBody(amountPaisa: Int, orderId: String, orderName: String): String = JSONObject()
        .put("return_url", RETURN_URL)
        .put("website_url", WEBSITE_URL)
        .put("amount", amountPaisa)
        .put("purchase_order_id", orderId)
        .put("purchase_order_name", orderName)
        .toString()

    fun lookupBody(pidx: String): String = JSONObject().put("pidx", pidx).toString()

    /** A payment Khalti has started: its id and the page to pay on. */
    data class Started(val pidx: String, val paymentUrl: String)

    fun parseStarted(json: String): Started? = try {
        val o = JSONObject(json)
        val pidx = o.optString("pidx")
        val url = o.optString("payment_url")
        if (pidx.isBlank() || !url.startsWith("https://")) null else Started(pidx, url)
    } catch (e: JSONException) {
        null
    }

    enum class Status {
        /** Paid. The only status that counts as success. */
        COMPLETED,

        /** Started, or being processed: not paid yet. */
        PENDING,

        /** The user backed out on Khalti's page. */
        CANCELED,

        /** Took too long. */
        EXPIRED,

        REFUNDED,
        FAILED,
        UNKNOWN,
    }

    /** Khalti's status words, which vary in case and spelling ("User canceled"). */
    fun status(text: String?): Status = when (text?.trim()?.lowercase()) {
        "completed" -> Status.COMPLETED
        "pending", "initiated" -> Status.PENDING
        "user canceled", "user cancelled", "canceled", "cancelled" -> Status.CANCELED
        "expired" -> Status.EXPIRED
        "refunded", "partially refunded" -> Status.REFUNDED
        "failed" -> Status.FAILED
        else -> Status.UNKNOWN
    }

    /** What Khalti says about a payment. */
    data class Checked(val status: Status, val transactionId: String?, val amountPaisa: Int?)

    fun parseLookup(json: String): Checked? = try {
        val o = JSONObject(json)
        if (!o.has("status")) {
            null
        } else {
            Checked(
                status = status(o.optString("status")),
                transactionId = o.optString("transaction_id").takeIf { it.isNotBlank() && it != "null" },
                amountPaisa = if (o.has("total_amount")) o.optInt("total_amount") else null
            )
        }
    } catch (e: JSONException) {
        null
    }

    /** What Khalti's page reported when it went to [RETURN_URL]. Only a hint: always confirm with a lookup. */
    data class Returned(val pidx: String?, val status: Status)

    /** Reads [url] if it is [RETURN_URL] with Khalti's query, otherwise null. */
    fun parseReturn(url: String): Returned? {
        if (!url.startsWith(RETURN_URL)) return null
        val query = url.substringAfter('?', "").substringBefore('#')
        val params = query.split('&').filter { '=' in it }.associate {
            decode(it.substringBefore('=')) to decode(it.substringAfter('='))
        }
        return Returned(params["pidx"]?.takeIf { it.isNotBlank() }, status(params["status"]))
    }

    private fun decode(text: String): String = try {
        java.net.URLDecoder.decode(text, "UTF-8")
    } catch (e: IllegalArgumentException) {
        text
    }

    /**
     * A short reason from one of Khalti's error replies, like
     * `{"detail":"Invalid token."}` or `{"amount":["Amount should be..."]}`,
     * for the log and the screen.
     */
    fun errorReason(json: String): String? = try {
        val o = JSONObject(json)
        o.optString("detail").takeIf { it.isNotBlank() }
            ?: o.keys().asSequence()
                .filter { it != "error_key" }
                .firstNotNullOfOrNull { key -> o.optJSONArray(key)?.optString(0)?.takeIf { it.isNotBlank() } }
    } catch (e: JSONException) {
        null
    }
}
