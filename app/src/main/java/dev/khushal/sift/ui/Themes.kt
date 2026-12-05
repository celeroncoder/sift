package dev.khushal.sift.ui

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** A named color scheme with a dark and a light variant. */
class Palette(val key: String, val name: String, val dark: SiftColors, val light: SiftColors)

object Themes {
    private fun scheme(
        dark: Boolean, bg: Long, chrome: Long, surface: Long, surfaceHi: Long,
        text: Long, muted: Long, faint: Long, accent: Long, accent2: Long, danger: Long,
    ): SiftColors {
        val a = Color(accent)
        return SiftColors(
            bg = Color(bg), chrome = Color(chrome), surface = Color(surface), surfaceHi = Color(surfaceHi),
            line = if (dark) Color(0x14FFFFFF) else Color(0x14000000),
            // Hierarchy by opacity of one label colour: secondary ~62%, tertiary ~40%.
            text = Color(text), muted = Color(text).copy(alpha = 0.62f), faint = Color(text).copy(alpha = 0.40f),
            accent = a, accent2 = Color(accent2),
            // Dark text on bright accents (lime, peach), light text on deep ones (blue, purple).
            onAccent = if (a.luminance() > 0.45f) Color(0xFF0C0D0F) else Color.White,
            danger = Color(danger), scrim = if (dark) Color(0x99000000) else Color(0x66000000), dark = dark,
        )
    }

    val all = listOf(
        Palette(
            "sift", "Sift",
            scheme(true, 0xFF0C0D0F, 0xFF15171A, 0xFF15171A, 0xFF1E2125, 0xFFF2F1EC, 0xFF9C9C96, 0xFF5F605C, 0xFFD4F25A, 0xFF6FD6A0, 0xFFFF7A6B),
            scheme(false, 0xFFF6F5F1, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFECEBE5, 0xFF111214, 0xFF68685F, 0xFFA5A59C, 0xFFC6EA3E, 0xFF3FB27F, 0xFFD9442F),
        ),
        Palette(
            "ocean", "Ocean",
            scheme(true, 0xFF0B0E14, 0xFF131823, 0xFF131823, 0xFF1C2331, 0xFFEEF2FA, 0xFF97A0B3, 0xFF5A6377, 0xFF3D8BFF, 0xFF9B6CFF, 0xFFFF6B6B),
            scheme(false, 0xFFF3F6FB, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFE6ECF5, 0xFF0F1626, 0xFF5D6779, 0xFFA2AABA, 0xFF0A6CFF, 0xFF7C4DFF, 0xFFD93A3A),
        ),
        Palette(
            "catppuccin", "Catppuccin",
            scheme(true, 0xFF1E1E2E, 0xFF181825, 0xFF262637, 0xFF313244, 0xFFCDD6F4, 0xFFA6ADC8, 0xFF6C7086, 0xFFCBA6F7, 0xFFF5C2E7, 0xFFF38BA8),
            scheme(false, 0xFFEFF1F5, 0xFFE6E9EF, 0xFFFFFFFF, 0xFFDCE0E8, 0xFF4C4F69, 0xFF6C6F85, 0xFF9CA0B0, 0xFF8839EF, 0xFFEA76CB, 0xFFD20F39),
        ),
        Palette(
            "dracula", "Dracula",
            scheme(true, 0xFF282A36, 0xFF21222C, 0xFF303241, 0xFF44475A, 0xFFF8F8F2, 0xFFBDBFCB, 0xFF6272A4, 0xFFBD93F9, 0xFFFF79C6, 0xFFFF5555),
            scheme(false, 0xFFFFFBEB, 0xFFF5F1DE, 0xFFFFFFFF, 0xFFECE7D3, 0xFF1F1F1F, 0xFF635D6D, 0xFF9E99A6, 0xFF644AC9, 0xFFA3144D, 0xFFCB3A2A),
        ),
        Palette(
            "nord", "Nord",
            scheme(true, 0xFF2E3440, 0xFF292E39, 0xFF3B4252, 0xFF434C5E, 0xFFECEFF4, 0xFFC1C7D3, 0xFF7B8394, 0xFF88C0D0, 0xFF81A1C1, 0xFFBF616A),
            scheme(false, 0xFFECEFF4, 0xFFE5E9F0, 0xFFFFFFFF, 0xFFD8DEE9, 0xFF2E3440, 0xFF4C566A, 0xFF8D96A8, 0xFF5E81AC, 0xFF88C0D0, 0xFFBF616A),
        ),
        Palette(
            "gruvbox", "Gruvbox",
            scheme(true, 0xFF282828, 0xFF1D2021, 0xFF32302F, 0xFF3C3836, 0xFFEBDBB2, 0xFFA89984, 0xFF7C6F64, 0xFFFABD2F, 0xFFFE8019, 0xFFFB4934),
            scheme(false, 0xFFFBF1C7, 0xFFF2E5BC, 0xFFFFF8DC, 0xFFEBDBB2, 0xFF3C3836, 0xFF665C54, 0xFF928374, 0xFFB57614, 0xFFAF3A03, 0xFF9D0006),
        ),
        Palette(
            "tokyonight", "Tokyo Night",
            scheme(true, 0xFF1A1B26, 0xFF16161E, 0xFF24283B, 0xFF2F3549, 0xFFC0CAF5, 0xFF9AA5CE, 0xFF565F89, 0xFF7AA2F7, 0xFFBB9AF7, 0xFFF7768E),
            scheme(false, 0xFFE1E2E7, 0xFFD5D6DB, 0xFFF5F5F8, 0xFFCBCCD3, 0xFF3760BF, 0xFF6172B0, 0xFF9699A3, 0xFF2E7DE9, 0xFF9854F1, 0xFFF52A65),
        ),
        Palette(
            "rosepine", "Rosé Pine",
            scheme(true, 0xFF191724, 0xFF16141F, 0xFF1F1D2E, 0xFF26233A, 0xFFE0DEF4, 0xFF908CAA, 0xFF6E6A86, 0xFFEBBCBA, 0xFFC4A7E7, 0xFFEB6F92),
            scheme(false, 0xFFFAF4ED, 0xFFF2E9E1, 0xFFFFFAF3, 0xFFF2E9E1, 0xFF575279, 0xFF797593, 0xFF9893A5, 0xFFD7827E, 0xFF907AA9, 0xFFB4637A),
        ),
        Palette(
            "solarized", "Solarized",
            scheme(true, 0xFF002B36, 0xFF00252E, 0xFF073642, 0xFF0D4250, 0xFFEEE8D5, 0xFF93A1A1, 0xFF657B83, 0xFFB58900, 0xFF268BD2, 0xFFDC322F),
            scheme(false, 0xFFFDF6E3, 0xFFF4EDD6, 0xFFFFFBEF, 0xFFEEE8D5, 0xFF073642, 0xFF586E75, 0xFF93A1A1, 0xFF268BD2, 0xFFB58900, 0xFFDC322F),
        ),
    )

    fun byKey(key: String?): Palette = all.firstOrNull { it.key == key } ?: all.first()

    const val MATERIAL = "material"

    /**
     * Material You: built from the wallpaper colors Android 12+ exposes as system resources.
     * Falls back to Ocean's colors on older versions.
     */
    fun material(context: Context): Palette {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return Palette(MATERIAL, "Material You", byKey("ocean").dark, byKey("ocean").light)
        fun c(id: Int) = context.getColor(id).toLong() and 0xFFFFFFFFL
        val r = android.R.color::class.java
        fun sys(name: String) = c(r.getField("system_$name").getInt(null))
        return Palette(
            MATERIAL, "Material You",
            scheme(true, sys("neutral1_900"), sys("neutral2_900"), sys("neutral1_800"), sys("neutral2_700"), sys("neutral1_50"), sys("neutral2_200"), sys("neutral2_400"), sys("accent1_200"), sys("accent3_200"), 0xFFFFB4AB),
            scheme(false, sys("neutral1_10"), sys("neutral2_50"), sys("neutral1_0"), sys("neutral2_100"), sys("neutral1_900"), sys("neutral2_700"), sys("neutral2_400"), sys("accent1_600"), sys("accent3_600"), 0xFFBA1A1A),
        )
    }

    /** Every theme the picker shows, with Material You resolved for this device. */
    fun choices(context: Context): List<Palette> = listOf(material(context)) + all

    fun resolve(context: Context, key: String?): Palette = if (key == MATERIAL) material(context) else byKey(key)
}
