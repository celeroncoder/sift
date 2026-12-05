package dev.khushal.sift.ingest

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import dev.khushal.sift.classify.Senders

/** Phone-number → name map of your contacts, cached briefly. Empty without READ_CONTACTS. */
object Contacts {
    private var cache: Map<String, String> = emptyMap()
    private var loadedAt = 0L

    data class Match(val name: String, val number: String)

    /** Contacts whose name or number contains [q], for the new-message screen. Local only. */
    suspend fun search(context: Context, q: String): List<Match> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return@withContext emptyList()
        val uri = if (q.isBlank()) ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        else android.net.Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, android.net.Uri.encode(q.trim()))
        val out = LinkedHashMap<String, Match>()
        runCatching {
            context.contentResolver.query(
                uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC",
            )?.use { c ->
                while (c.moveToNext() && out.size < 40) {
                    val name = c.getString(0) ?: continue
                    val number = c.getString(1) ?: continue
                    out.putIfAbsent(Senders.phoneKey(number) ?: number, Match(name, number))
                }
            }
        }
        out.values.toList()
    }

    @Synchronized
    fun load(context: Context): Map<String, String> {
        if (System.currentTimeMillis() - loadedAt < 60_000) return cache
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyMap()
        val map = HashMap<String, String>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val key = Senders.phoneKey(c.getString(0) ?: continue) ?: continue
                    map.putIfAbsent(key, c.getString(1) ?: continue)
                }
            }
        }
        cache = map
        loadedAt = System.currentTimeMillis()
        return map
    }
}
