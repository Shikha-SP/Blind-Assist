package io.github.shikhasp.netra.feature.plus

import android.util.Log
import io.github.shikhasp.netra.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Talks to Khalti's ePayment API.
 *
 * The secret key comes from `local.properties` (KHALTI_SECRET_KEY), and is
 * Khalti's sandbox key unless KHALTI_BASE_URL says otherwise. Keeping a
 * secret key in an app is only acceptable for a test account: a real Netra
 * would make these two calls from its own server, so the key never ships.
 */
class KhaltiClient(
    private val secretKey: String = BuildConfig.KHALTI_SECRET_KEY,
    private val baseUrl: String = BuildConfig.KHALTI_BASE_URL,
) {
    /** False when no key was set, and Netra Plus stays a free demo. */
    val isConfigured: Boolean get() = secretKey.isNotBlank()

    /** True when payments go to Khalti's sandbox, with test money. */
    val isSandbox: Boolean get() = baseUrl.startsWith(Khalti.SANDBOX_URL)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    sealed interface Result<out T> {
        data class Ok<T>(val value: T) : Result<T>

        /** [reason] is for the log and the screen; [offline] means it never reached Khalti. */
        data class Failed(val reason: String, val offline: Boolean = false) : Result<Nothing>
    }

    suspend fun start(amountPaisa: Int, orderId: String, orderName: String): Result<Khalti.Started> {
        val body = Khalti.initiateBody(amountPaisa, orderId, orderName)
        return post("epayment/initiate/", body) { Khalti.parseStarted(it) }
    }

    suspend fun check(pidx: String): Result<Khalti.Checked> = post("epayment/lookup/", Khalti.lookupBody(pidx)) { body ->
        Khalti.parseLookup(body)
    }

    private suspend fun <T> post(path: String, json: String, parse: (String) -> T?): Result<T> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(baseUrl + path)
            .header("Authorization", "Key $secretKey")
            .post(json.toRequestBody(JSON))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val value = if (response.isSuccessful) parse(body) else null
                if (value != null) {
                    Result.Ok(value)
                } else {
                    val reason = Khalti.errorReason(body) ?: "HTTP ${response.code}"
                    Log.w(TAG, "$path failed: $reason")
                    Result.Failed(reason)
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "$path: no connection", e)
            Result.Failed(e.message ?: "no connection", offline = true)
        }
    }

    private companion object {
        const val TAG = "Khalti"
        val JSON = "application/json".toMediaType()
    }
}
