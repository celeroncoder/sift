package dev.khushal.sift.data

import android.content.Context

/** Non-secret app settings. Secrets live in [KeyVault]. */
class Prefs(context: Context) {
    private val ctx = context.applicationContext
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var imported: Boolean
        get() = p.getBoolean("imported", false)
        set(v) = p.edit().putBoolean("imported", v).apply()

    var lastSmsId: Long
        get() = p.getLong("last_sms_id", 0)
        set(v) = p.edit().putLong("last_sms_id", v).apply()

    var lastMmsId: Long
        get() = p.getLong("last_mms_id", 0)
        set(v) = p.edit().putLong("last_mms_id", v).apply()

    var theme: String
        get() = p.getString("theme", null) ?: "sift"
        set(v) = p.edit().putString("theme", v).apply()

    /** "system", "light" or "dark". */
    var appearance: String
        get() = p.getString("appearance", null) ?: "system"
        set(v) = p.edit().putString("appearance", v).apply()

    var themedIcon: Boolean
        get() = p.getBoolean("themed_icon", true)
        set(v) = p.edit().putBoolean("themed_icon", v).apply()

    var logosEnabled: Boolean
        get() = p.getBoolean("logos", true)
        set(v) = p.edit().putBoolean("logos", v).apply()

    /** Why the last AI run stopped early (bad key, unavailable model, rate limits); null when fine. */
    var aiLastError: String?
        get() = p.getString("ai_last_error", null)
        set(v) = p.edit().putString("ai_last_error", v).apply()

    /** Message ids of one-time codes you removed before they expired. */
    var dismissedOtps: Set<Long>
        get() = p.getStringSet("dismissed_otps", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
        set(v) = p.edit().putStringSet("dismissed_otps", v.sorted().takeLast(200).map { it.toString() }.toSet()).apply()

    /** Swipe actions: "read", "archive", "spam" or "none". */
    var swipeRight: String
        get() = p.getString("swipe_right", null) ?: "read"
        set(v) = p.edit().putString("swipe_right", v).apply()
    var swipeLeft: String
        get() = p.getString("swipe_left", null) ?: "archive"
        set(v) = p.edit().putString("swipe_left", v).apply()

    var crashReports: Boolean
        get() = p.getBoolean("crash_reports", true)
        set(v) = p.edit().putBoolean("crash_reports", v).apply()

    var extractVersion: Int
        get() = p.getInt("extract_version", 0)
        set(v) = p.edit().putInt("extract_version", v).apply()

    var aiEnabled: Boolean
        get() = p.getBoolean("ai_enabled", false)
        set(v) = p.edit().putBoolean("ai_enabled", v).apply()

    var aiModel: String
        get() = p.getString("ai_model", null)?.takeUnless { it in RETIRED_MODELS } ?: DEFAULT_MODEL
        set(v) = p.edit().putString("ai_model", v.trim().ifEmpty { DEFAULT_MODEL }).apply()

    var apiKey: String?
        get() = KeyVault.getSecret(ctx, "nvidia_api_key")
        set(v) = KeyVault.putSecret(ctx, "nvidia_api_key", v?.trim())

    val aiReady: Boolean get() = aiEnabled && !apiKey.isNullOrBlank()

    companion object {
        const val DEFAULT_MODEL = "nvidia/nemotron-3.5-bolt-e4b"

        /**
         * Quick picks, in fallback order. These answered on a free build.nvidia.com account in Oct 2026;
         * many catalog models (Gemma 3, Mistral Nemo...) reply "not found for account" on the free tier.
         */
        val SUGGESTED_MODELS = listOf("nvidia/nemotron-3.5-bolt-e4b", "nvidia/nemotron-3.5-lightning-30b-a3b", "openai/gpt-oss-20b")

        /** Retired or free-tier-unavailable models; a saved choice of one falls back to the default. */
        private val RETIRED_MODELS = setOf(
            "meta/llama-3.3-70b-instruct", "meta/llama-3.1-8b-instruct", "meta/llama-3.1-70b-instruct",
            "google/gemma-3-12b-it",
        )
    }
}
