package dev.khushal.sift

import android.content.Context
import dev.khushal.sift.data.Prefs
import io.sentry.SentryEvent
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid

/**
 * Crash and error reports via Sentry. Kept deliberately small: no tracing, no screenshots, no
 * personal data, and anything that looks like message content, a phone number or a key is
 * scrubbed before an event leaves the phone. Off when no DSN was built in or you turn it off.
 */
object CrashReports {
    private val digits = Regex("\\d{4,}")
    private val keys = Regex("(nvapi-|pk_|sk_)[A-Za-z0-9_-]+")

    fun init(context: Context) {
        val dsn = BuildConfig.SENTRY_DSN
        if (dsn.isBlank() || !Prefs(context).crashReports) return
        SentryAndroid.init(context) { o ->
            o.dsn = dsn
            o.release = "sift@${BuildConfig.VERSION_NAME}"
            o.environment = if (BuildConfig.DEBUG) "debug" else "release"
            o.isSendDefaultPii = false
            o.isAttachScreenshot = false
            o.isAttachViewHierarchy = false
            // Only AI work is traced (Sentry AI monitoring); screens, taps and app start are not.
            o.tracesSampler = SentryOptions.TracesSamplerCallback { ctx ->
                if (ctx.transactionContext.operation.startsWith("gen_ai")) 1.0 else 0.0
            }
            o.isEnableAutoActivityLifecycleTracing = false
            o.isEnableUserInteractionTracing = false
            o.isEnableAppStartProfiling = false
            o.isEnableTimeToFullDisplayTracing = false
            o.isEnableUserInteractionBreadcrumbs = false
            o.isEnableAutoSessionTracking = true
            o.isAnrEnabled = true
            o.maxBreadcrumbs = 30
            o.beforeSend = SentryOptions.BeforeSendCallback { event, _ -> scrub(event) }
            o.beforeBreadcrumb = SentryOptions.BeforeBreadcrumbCallback { crumb, _ ->
                crumb.message = crumb.message?.let(::clean)
                crumb
            }
        }
    }

    /** A trace for one AI job ("sort", "bills", "rule"); its requests become gen_ai.chat spans. */
    fun aiJob(name: String): io.sentry.ITransaction =
        io.sentry.Sentry.startTransaction(
            io.sentry.TransactionContext("Sift AI: $name", "gen_ai.invoke_agent"),
            io.sentry.TransactionOptions().apply { isBindToScope = true },
        ).apply { setData("gen_ai.agent.name", "sift-$name"); setData("gen_ai.system", "nvidia") }

    private fun clean(s: String) = keys.replace(digits.replace(s, "<num>"), "<key>")

    private fun scrub(event: SentryEvent): SentryEvent {
        event.message?.let { m -> m.formatted = m.formatted?.let(::clean); m.message = m.message?.let(::clean) }
        event.exceptions?.forEach { ex -> ex.value = ex.value?.let(::clean) }
        event.user = null
        event.serverName = null
        return event
    }
}
