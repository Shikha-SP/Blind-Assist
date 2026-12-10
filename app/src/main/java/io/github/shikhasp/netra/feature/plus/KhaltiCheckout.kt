package io.github.shikhasp.netra.feature.plus

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract

/**
 * Khalti's payment page, inside Netra.
 *
 * The page is Khalti's own, read by the screen reader like any website. When
 * the user has paid or cancelled, Khalti sends the page to
 * [Khalti.RETURN_URL]; this stops there and hands the address back, and
 * Netra then confirms the payment with Khalti itself.
 */
class KhaltiCheckout : ComponentActivity() {

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled") // Khalti's page needs JavaScript.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Pay with Khalti"
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            contentDescription = "Khalti payment page"
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    if (!url.startsWith(Khalti.RETURN_URL)) return false
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_RETURN, url))
                    finish()
                    return true
                }
            }
        }
        setContentView(web)
        // Back steps back through Khalti's pages first, then leaves without paying.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (web.canGoBack()) web.goBack() else finish()
                }
            }
        )
        if (savedInstanceState == null) {
            intent.getStringExtra(EXTRA_URL)?.let(web::loadUrl) ?: finish()
        } else {
            web.restoreState(savedInstanceState)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    /** Opens the payment page at the given address; gives back where Khalti sent it, or null if the user left. */
    class Pay : ActivityResultContract<String, String?>() {
        override fun createIntent(context: Context, input: String): Intent = Intent(context, KhaltiCheckout::class.java).putExtra(EXTRA_URL, input)

        override fun parseResult(resultCode: Int, intent: Intent?): String? = intent?.getStringExtra(EXTRA_RETURN)?.takeIf { resultCode == Activity.RESULT_OK }
    }

    private companion object {
        const val EXTRA_URL = "payment_url"
        const val EXTRA_RETURN = "return_url"
    }
}
