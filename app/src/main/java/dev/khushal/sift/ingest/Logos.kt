package dev.khushal.sift.ingest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.util.LruCache
import dev.khushal.sift.classify.SenderId
import dev.khushal.sift.classify.Senders
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.SiftDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Pictures for conversations: contact photos for people (local, no network) and logos for
 * businesses. A business's website comes from a table of common Indian sender IDs or from links
 * in its messages; the logo is fetched from logo.dev (key built in at compile time) or a public
 * favicon service, then cached on disk. Only the website name leaves the phone.
 */
object Logos {
    /** Sender-ID prefixes → website, longest prefix first. Checked against logo.dev search results. */
    private val brands = listOf(
        "HDFCLI" to "hdfclife.com", "HDFC" to "hdfcbank.com", "ICICIP" to "iciciprulife.com", "ICICI" to "icicibank.com",
        "SBICRD" to "sbicard.com", "SBICARD" to "sbicard.com", "SBI" to "onlinesbi.sbi", "AXIS" to "axisbank.com", "KOTAK" to "kotak.com",
        "PAYTM" to "paytm.com", "PYTM" to "paytm.com", "AMAZON" to "amazon.in", "AMZN" to "amazon.in", "FLPKRT" to "flipkart.com",
        "FLIPKART" to "flipkart.com", "MYNTRA" to "myntra.com", "SWIGGY" to "swiggy.com", "ZOMATO" to "zomato.com", "JIOMRT" to "jiomart.com",
        "JIO" to "jio.com", "AIRTEL" to "airtel.in", "AIRMTA" to "airtel.in", "VICARE" to "myvi.in", "VFCARE" to "myvi.in", "VMVI" to "myvi.in",
        "BLUDRT" to "bluedart.com", "UIDAI" to "uidai.gov.in", "IRCTC" to "irctc.co.in", "OLACAB" to "olacabs.com", "OLA" to "olacabs.com",
        "UBER" to "uber.com", "AJIO" to "ajio.com", "ZRODHA" to "zerodha.com", "ZERODH" to "zerodha.com", "GROWW" to "groww.in",
        "CRED" to "cred.club", "PHONPE" to "phonepe.com", "PHONEPE" to "phonepe.com", "YESBNK" to "yesbank.in", "IDFC" to "idfcfirstbank.com",
        "INDUS" to "indusind.com", "BAJAJ" to "bajajfinserv.in", "BFL" to "bajajfinserv.in", "TATAPW" to "tatapower.com", "TATANU" to "tataneu.com",
        "ACTFBR" to "actcorp.in", "NYKAA" to "nykaa.com", "MMTRIP" to "makemytrip.com", "MAKEMY" to "makemytrip.com", "BIGBSK" to "bigbasket.com",
        "BLNKIT" to "blinkit.com", "BLINKI" to "blinkit.com", "ZEPTO" to "zeptonow.com", "RAPIDO" to "rapido.bike", "LICIND" to "licindia.in",
        "BOB" to "bankofbaroda.in", "PNB" to "pnbindia.in", "CANBNK" to "canarabank.com", "UNIONB" to "unionbankofindia.co.in",
        "AUBANK" to "aubank.in", "SCBANK" to "sc.com", "HSBC" to "hsbc.co.in", "DELHIV" to "delhivery.com", "DELHVY" to "delhivery.com",
        "EKART" to "ekartlogistics.com", "DMART" to "dmart.in", "DOMINO" to "dominos.co.in", "NETFLX" to "netflix.com", "HOTSTR" to "hotstar.com",
        "SPOTFY" to "spotify.com", "SPTIFY" to "spotify.com", "GOIBIB" to "goibibo.com", "INDIGO" to "goindigo.in", "AIRIND" to "airindia.com",
        "PVR" to "pvrcinemas.com", "BMSHOW" to "bookmyshow.com", "MEESHO" to "meesho.com", "LENSKT" to "lenskart.com", "LNSKRT" to "lenskart.com",
        "ACKO" to "acko.com", "PLCYBZ" to "policybazaar.com", "POLBAZ" to "policybazaar.com", "SLICE" to "sliceit.com", "ONECRD" to "getonecard.app",
        "JUPITR" to "jupiter.money", "FIMONY" to "fi.money", "AMEX" to "americanexpress.com", "BSES" to "bsesdelhi.com", "BESCOM" to "bescom.org",
        "MSEDCL" to "mahadiscom.in", "MAHADI" to "mahadiscom.in", "ADANI" to "adanielectricity.com", "IGL" to "iglonline.net",
        "GOOGLE" to "google.com", "WHATSA" to "whatsapp.com", "APPLE" to "apple.com", "MSFT" to "microsoft.com",
    ).sortedByDescending { it.first.length }

    private val shorteners = setOf(
        "bit.ly", "tinyurl.com", "t.co", "goo.gl", "rb.gy", "cutt.ly", "is.gd", "ow.ly", "buff.ly", "shorturl.at", "tiny.cc", "s.id",
        "v.gd", "wa.me", "g.co", "youtu.be", "l.ead.me", "play.google.com", "apps.apple.com", "google.com", "i.mtr.cool", "1kx.in",
        "amzn.to", "fkrt.it", "myntr.it", "sbi.co", "hdfc.bank", "jio.co", "airtel.in.in", "bitly.ws",
    )
    private val hostRe = Regex("(?:https?://)?(?:www\\.|m\\.)?((?:[a-z0-9-]+\\.)+[a-z]{2,})(?=[/?#:\\s]|$)", RegexOption.IGNORE_CASE)
    private val secondLevel = setOf("co.in", "gov.in", "org.in", "net.in", "ac.in", "bank.in", "co.uk", "com.au", "nic.in", "res.in")

    fun brandDomain(brand: String): String? {
        val b = brand.uppercase().replace(" ", "")
        return brands.firstOrNull { b.startsWith(it.first) }?.second
    }

    /** The website most linked in these messages, ignoring link shorteners and app stores. */
    fun domainFromText(bodies: List<String>): String? {
        val counts = HashMap<String, Int>()
        for (body in bodies) for (m in hostRe.findAll(body)) {
            val host = m.groupValues[1].lowercase()
            val labels = host.split('.')
            if (labels.size < 2 || labels.last().length > 6) continue
            val tail2 = labels.takeLast(2).joinToString(".")
            val domain = if (tail2 in secondLevel && labels.size >= 3) labels.takeLast(3).joinToString(".") else tail2
            if (domain in shorteners || host in shorteners) continue
            counts[domain] = (counts[domain] ?: 0) + 1
        }
        return counts.maxByOrNull { it.value }?.key
    }

    /** Works out a website for every business sender that doesn't have one yet. Cheap; runs after each sync. */
    suspend fun resolveDomains(context: Context) {
        if (!Prefs(context).logosEnabled) return
        val dao = SiftDb.get(context).dao()
        for (s in dao.sendersWithoutDomain()) {
            val brand = s.threadKey.substringAfter(':')
            val domain = brandDomain(brand) ?: domainFromText(dao.recentBodies(s.threadKey, 40)) ?: ""
            dao.setDomain(s.threadKey, domain)
        }
    }

    // --- Images ---

    private val memory = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val misses = HashSet<String>()
    private val fetches = Semaphore(3)
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()

    fun cached(key: String): Bitmap? = memory.get(key)

    /** Contact photo for a phone number, if the contact has one. Local only. */
    suspend fun contactPhoto(context: Context, address: String): Bitmap? = withContext(Dispatchers.IO) {
        val key = "c:" + (Senders.phoneKey(address) ?: return@withContext null)
        memory.get(key)?.let { return@withContext it }
        if (key in misses) return@withContext null
        val bmp = runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { photo ->
                    context.contentResolver.openInputStream(Uri.parse(photo))?.use(BitmapFactory::decodeStream)
                } else null
            }
        }.getOrNull()
        if (bmp != null) memory.put(key, bmp) else misses += key
        bmp
    }

    /** Logo for a website: memory, then disk, then network. Failures are remembered for a week. */
    suspend fun logo(context: Context, domain: String): Bitmap? = withContext(Dispatchers.IO) {
        if (domain.isBlank()) return@withContext null
        val key = "d:$domain"
        memory.get(key)?.let { return@withContext it }
        if (key in misses) return@withContext null
        val dir = File(context.cacheDir, "logos").apply { mkdirs() }
        val file = File(dir, "$domain.png")
        val miss = File(dir, "$domain.none")
        if (file.exists()) BitmapFactory.decodeFile(file.path)?.let { memory.put(key, it); return@withContext it }
        if (miss.exists() && System.currentTimeMillis() - miss.lastModified() < 7L * 86_400_000) { misses += key; return@withContext null }
        val prefs = Prefs(context)
        if (!prefs.logosEnabled || dev.khushal.sift.BuildConfig.LOGO_DEV_KEY.isBlank()) return@withContext null
        val bytes = fetches.withPermit { fetch(domain, dev.khushal.sift.BuildConfig.LOGO_DEV_KEY) }
        val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.takeIf { it.width >= 32 }
        if (bmp != null) {
            file.writeBytes(bytes)
            memory.put(key, bmp)
        } else {
            miss.writeText("")
            misses += key
        }
        bmp
    }

    /** Builds without a logo.dev key fetch nothing: senders keep their initials. */
    private fun fetch(domain: String, token: String?): ByteArray? {
        if (token.isNullOrBlank()) return null
        val url = "https://img.logo.dev/$domain?token=$token&size=128&format=png&fallback=404"
        return runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
        }.getOrNull()
    }

    /** Forget every cached logo (after changing the key or turning logos back on). */
    fun clear(context: Context) {
        memory.evictAll()
        misses.clear()
        File(context.cacheDir, "logos").deleteRecursively()
    }

    fun isBusiness(address: String) = Senders.parse(address) !is SenderId.Phone
}
