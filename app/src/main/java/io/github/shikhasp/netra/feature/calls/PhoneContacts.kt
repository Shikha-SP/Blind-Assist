package io.github.shikhasp.netra.feature.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * The phone's contacts, read on the phone and never sent anywhere. Only
 * names and numbers, one number per person.
 */
class PhoneContacts(context: Context) {
    private val app = context.applicationContext

    @Volatile
    private var cache: List<PhoneContact>? = null
    private var loadedAt = 0L

    fun hasPermission() =
        ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Everyone with a phone number. Blocking: call off the main thread. */
    fun load(): List<PhoneContact> {
        if (!hasPermission()) return emptyList()
        cache?.takeIf { SystemClock.elapsedRealtime() - loadedAt < CACHE_MS }?.let { return it }
        // Per person, their default number if they have one, else a mobile, else the first.
        val best = LinkedHashMap<Long, Pair<PhoneContact, Int>>()
        val projection = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.IS_SUPER_PRIMARY, Phone.TYPE)
        try {
            app.contentResolver.query(Phone.CONTENT_URI, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val number = c.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                    val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    val rank = when {
                        c.getInt(3) != 0 -> 2
                        c.getInt(4) == Phone.TYPE_MOBILE -> 1
                        else -> 0
                    }
                    val current = best[id]
                    if (current == null || rank > current.second) best[id] = PhoneContact(name, number) to rank
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Couldn't read contacts", e)
            return emptyList()
        }
        return best.values.map { it.first }.also {
            cache = it
            loadedAt = SystemClock.elapsedRealtime()
        }
    }

    /**
     * Names of starred contacts, the people most likely to be called, so the
     * recognizer can be told to listen for them. Blocking.
     */
    fun favouriteNames(): List<String> {
        if (!hasPermission()) return emptyList()
        return try {
            app.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
                "${ContactsContract.Contacts.STARRED} = 1",
                null,
                null
            )?.use { c ->
                buildList<String> { while (c.moveToNext()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { add(it) } }
            }.orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "Couldn't read starred contacts", e)
            emptyList()
        }
    }

    private companion object {
        const val TAG = "Netra"
        const val CACHE_MS = 60_000L
    }
}
