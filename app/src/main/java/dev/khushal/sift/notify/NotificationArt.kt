package dev.khushal.sift.notify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.ingest.Logos
import dev.khushal.sift.ui.Themes

/** Pictures and colors for notifications, matching what the app shows. */
object NotificationArt {
    private const val SIZE = 192

    /** Accent of the current theme, for the small icon tint. */
    fun accent(context: Context): Int = Themes.resolve(context, Prefs(context).theme).dark.accent.toArgb()

    /** The sender's logo or contact photo, else colored initials; always a circle. */
    suspend fun avatar(context: Context, name: String, address: String, domain: String?, tint: Int): Bitmap {
        val business = Logos.isBusiness(address)
        val src = if (business) domain?.takeIf { it.isNotBlank() }?.let { Logos.logo(context, it) } else Logos.contactPhoto(context, address)
        return if (src != null) circle(src, business) else initials(name, tint)
    }

    private fun circle(src: Bitmap, logo: Boolean): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawCircle(SIZE / 2f, SIZE / 2f, SIZE / 2f, p.apply { color = if (logo) 0xFFFFFFFF.toInt() else 0xFF2A2D33.toInt() })
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        val pad = if (logo) SIZE * 0.18f else 0f
        c.drawBitmap(src, Rect(0, 0, src.width, src.height), RectF(pad, pad, SIZE - pad, SIZE - pad), p)
        return out
    }

    private fun initials(name: String, tint: Int): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawCircle(SIZE / 2f, SIZE / 2f, SIZE / 2f, p.apply { color = tint })
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it[0].isLetterOrDigit() }
        val text = when {
            name.trim().startsWith("+") || name.firstOrNull()?.isDigit() == true -> "#"
            words.size >= 2 -> "${words[0][0]}${words[1][0]}"
            words.size == 1 -> words[0].take(2)
            else -> "?"
        }.uppercase()
        p.color = 0xFF0C0D0F.toInt()
        p.textSize = SIZE * 0.38f
        p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        p.textAlign = Paint.Align.CENTER
        val y = SIZE / 2f - (p.descent() + p.ascent()) / 2
        c.drawText(text, SIZE / 2f, y, p)
        return out
    }
}
