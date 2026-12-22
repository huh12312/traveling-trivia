package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.llm.LlmDefaults
import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import io.github.huh12312.travelingtrivia.llm.LlmException
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

/** Keeps API keys out of anything a person or a log might see. */
internal object Secrets {
    private const val MASK = "[key hidden]"

    // Anything shaped like a provider key or a bearer credential, in case text carries a key other
    // than the one we were given (for example a provider echoing a header back in an error).
    private val keyLike = Regex("""\bsk-[A-Za-z0-9_\-]{8,}""")
    private val bearer = Regex("""(?i)\b(bearer|x-api-key:?)\s+[^\s"',;]+""")

    fun scrub(text: String, apiKey: String): String {
        var out = text
        val key = apiKey.trim()
        if (key.length >= 4) out = out.replace(key, MASK)
        out = keyLike.replace(out, MASK)
        out = bearer.replace(out) { "${it.groupValues[1]} $MASK" }
        return out
    }
}

/**
 * A reason the key cannot be sent at all, or null when it looks usable. Catches the usual paste
 * accidents (nothing pasted, a line break or a space in the middle) before they become a confusing
 * HTTP error.
 */
internal fun keyProblem(settings: LlmSettings): String? {
    val key = settings.apiKey.trim()
    return when {
        key.isEmpty() -> "Add your ${settings.provider.displayName} API key in settings first."
        key.any { it !in '!'..'~' } ->
            "That ${settings.provider.displayName} API key has spaces or unusual characters in it. Paste it again."
        else -> null
    }
}

/** Who and what a call was for, so error text can name them. */
internal data class CallContext(val provider: LlmProvider, val model: String, val apiKey: String) {
    constructor(settings: LlmSettings) : this(settings.provider, LlmDefaults.resolvedModel(settings), settings.apiKey)

    val name: String get() = provider.displayName

    override fun toString(): String = "CallContext(provider=$provider, model=$model, apiKey=[key hidden])"
}

/**
 * Builds the player-facing error for [kind]. [detail] is provider-supplied text; it is only shown
 * for the kinds where it helps, and always scrubbed and shortened.
 */
internal fun CallContext.failure(kind: LlmErrorKind, detail: String? = null): LlmException {
    val extra = detail?.let { Secrets.scrub(it, apiKey).replace(Regex("\\s+"), " ").trim().take(240) }
        ?.takeIf { it.isNotEmpty() }
    val text = when (kind) {
        LlmErrorKind.AUTH ->
            "$name did not accept that API key. Check that it was pasted in full, is still active, " +
                "and belongs to $name."
        LlmErrorKind.BILLING ->
            "Your $name account is out of credit or has reached its spending limit. Add credit or " +
                "raise the limit, then try again."
        LlmErrorKind.RATE_LIMIT ->
            "$name is rate-limiting this key right now. Wait a minute and try again."
        LlmErrorKind.MODEL_NOT_FOUND ->
            "$name does not have a model called \"$model\", or this key cannot use it. Pick a " +
                "different model in settings." + extra.asSuffix()
        LlmErrorKind.REFUSAL ->
            "The model declined to write about this theme. Try rewording the theme or your notes." +
                extra.asSuffix()
        LlmErrorKind.NETWORK ->
            "Could not reach $name. Check your internet connection and try again."
        LlmErrorKind.TIMEOUT ->
            "$name took too long to respond. Try again, or ask for fewer questions."
        LlmErrorKind.SERVER ->
            "$name is having trouble right now. Try again in a few minutes, or pick a different model." +
                extra.asSuffix()
        LlmErrorKind.BAD_REQUEST ->
            "$name rejected the request" + (extra?.let { ": $it" } ?: ". The model \"$model\" may not support it.")
        LlmErrorKind.BAD_OUTPUT ->
            "The model's reply was cut off or was not in the expected format. Try again, or pick a " +
                "more capable model."
        LlmErrorKind.NO_WEB_SEARCH ->
            "The model \"$model\" cannot search the web."
        LlmErrorKind.UNKNOWN ->
            "Something went wrong while talking to $name." + extra.asSuffix()
    }
    return LlmException(kind, Secrets.scrub(text, apiKey))
}

private fun String?.asSuffix(): String = this?.let { " ($it)" } ?: ""

/** Turns any failure into a scrubbed [LlmException]; provider code throws these directly where it can. */
internal fun Throwable.toLlmException(settings: LlmSettings): LlmException = toLlmException(CallContext(settings))

internal fun Throwable.toLlmException(context: CallContext): LlmException = when (this) {
    is LlmException -> LlmException(kind, Secrets.scrub(message.orEmpty(), context.apiKey))
    is IOException -> context.failure(ioKind())
    else -> context.failure(LlmErrorKind.UNKNOWN, "${this::class.java.simpleName}: ${message.orEmpty()}")
}

internal fun IOException.ioKind(): LlmErrorKind = when {
    this is SocketTimeoutException -> LlmErrorKind.TIMEOUT
    this is InterruptedIOException && message?.contains("timeout", ignoreCase = true) == true -> LlmErrorKind.TIMEOUT
    else -> LlmErrorKind.NETWORK
}
