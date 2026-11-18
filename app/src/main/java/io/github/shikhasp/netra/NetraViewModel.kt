package io.github.shikhasp.netra

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope

/**
 * Keeps [NetraController] alive across activity recreation.
 *
 * Without this, every configuration change — a rotation, switching light/dark,
 * changing the system font size — built a fresh controller, which meant loading
 * the 297 MB language model and the 63 MB voice again from scratch. On a phone
 * with 1.5 GB free that is enough to get the app killed.
 */
class NetraViewModel(application: Application) : AndroidViewModel(application) {

    val controller: NetraController = NetraController(
        context = application,
        scope = viewModelScope
    )

    override fun onCleared() {
        super.onCleared()
        controller.shutdown()
    }
}
