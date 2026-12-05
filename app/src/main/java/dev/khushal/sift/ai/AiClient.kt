package dev.khushal.sift.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Minimal client for NVIDIA build's OpenAI-compatible chat endpoint. */
class AiClient(private val apiKey: String, private val model: String) {
    class RateLimited : IOException("Rate limited")

    /** The model doesn't exist for this account (free tier) or was retired. */
    class ModelUnavailable(val model: String) : IOException("$model isn't available on this NVIDIA account")

    class BadKey : IOException("NVIDIA rejected the API key")

    data class Completion(val content: String, val promptTokens: Int, val completionTokens: Int)

    fun complete(system: String, user: String): Completion = completePrompt("$system\n\n$user")

    /** One chat request, recorded as a Sentry gen_ai.chat span (model, tokens, timing; never the text). */
    fun completePrompt(prompt: String): Completion {
        val parent = io.sentry.Sentry.getSpan()
        val span = parent?.startChild("gen_ai.chat", "chat $model")
            ?: io.sentry.Sentry.startTransaction("chat $model", "gen_ai.chat")
        span.setData("gen_ai.operation.name", "chat")
        span.setData("gen_ai.system", "nvidia")
        span.setData("gen_ai.request.model", model)
        return try {
            request(prompt).also { r ->
                span.setData("gen_ai.response.model", model)
                span.setData("gen_ai.usage.input_tokens", r.promptTokens)
                span.setData("gen_ai.usage.output_tokens", r.completionTokens)
                span.setData("gen_ai.usage.total_tokens", r.promptTokens + r.completionTokens)
                span.finish(io.sentry.SpanStatus.OK)
            }
        } catch (e: Exception) {
            span.throwable = e
            span.finish(
                when (e) {
                    is RateLimited -> io.sentry.SpanStatus.RESOURCE_EXHAUSTED
                    is BadKey -> io.sentry.SpanStatus.UNAUTHENTICATED
                    is ModelUnavailable -> io.sentry.SpanStatus.NOT_FOUND
                    else -> io.sentry.SpanStatus.INTERNAL_ERROR
                },
            )
            throw e
        }
    }

    private fun request(prompt: String): Completion {
        val body = JSONObject()
            .put("model", model)
            .put("temperature", 0)
            // Reasoning models spend tokens thinking before they answer.
            .put("max_tokens", 3000)
            // Instructions and data go in one user turn: some catalog models (Gemma) reject a system role.
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            .toString()
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (res.code == 429) throw RateLimited()
            if (res.code == 401 || res.code == 403) throw BadKey()
            if (res.code == 404 || res.code == 410) throw ModelUnavailable(model)
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}: ${text.take(300)}")
            val json = JSONObject(text)
            val usage = json.optJSONObject("usage")
            return Completion(
                content = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content"),
                promptTokens = usage?.optInt("prompt_tokens") ?: 0,
                completionTokens = usage?.optInt("completion_tokens") ?: 0,
            )
        }
    }

    companion object {
        /**
         * Runs [call] with the saved model; if that model is unavailable, tries the suggested
         * ones in order and remembers the first that works.
         */
        fun <T> withFallback(prefs: dev.khushal.sift.data.Prefs, apiKey: String, call: (AiClient) -> T): T {
            val models = (listOf(prefs.aiModel) + dev.khushal.sift.data.Prefs.SUGGESTED_MODELS).distinct()
            var last: Exception? = null
            for (m in models) {
                try {
                    val result = call(AiClient(apiKey, m))
                    if (m != prefs.aiModel) prefs.aiModel = m
                    return result
                } catch (e: ModelUnavailable) {
                    last = e
                }
            }
            throw last ?: ModelUnavailable(prefs.aiModel)
        }

        /** A short, human explanation of a failed request. */
        fun explain(e: Exception): String = when (e) {
            is RateLimited -> "NVIDIA is rate-limiting requests. Try again in a minute."
            is BadKey -> "NVIDIA rejected the API key. Check it in Settings."
            is ModelUnavailable -> "None of the suggested models are available on this account. Pick another model id from build.nvidia.com."
            is java.net.UnknownHostException, is java.net.SocketTimeoutException -> "Couldn't reach NVIDIA. Check your connection."
            else -> e.message ?: "Something went wrong."
        }

        const val ENDPOINT = "https://integrate.api.nvidia.com/v1/chat/completions"
        private val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
