package com.example.domain.focused

import java.net.URI
import java.util.Locale

data class ParsedYouTubeChannel(
    val channelIdentifier: String,
    val identifierType: YouTubeIdentifierType,
    val displayName: String,
    val channelUrl: String
)

enum class YouTubeValidationError {
    EMPTY,
    NOT_YOUTUBE_DOMAIN,
    VIDEO_OR_SHORTS_URL,
    INVALID_FORMAT,
    DUPLICATE
}

sealed interface YouTubeValidationResult {
    data class Valid(val channel: ParsedYouTubeChannel) : YouTubeValidationResult
    data class Invalid(val error: YouTubeValidationError) : YouTubeValidationResult
}

enum class WebsiteValidationError {
    EMPTY,
    INVALID_HOST,
    DUPLICATE
}

sealed interface WebsiteValidationResult {
    data class Valid(val normalizedDomain: String) : WebsiteValidationResult
    data class Invalid(val error: WebsiteValidationError) : WebsiteValidationResult
}

/**
 * Validates and normalizes YouTube channel URLs, `@handles`, and `UC...` channel IDs
 * entirely offline with zero network requests.
 */
object YouTubeChannelValidator {

    private val HANDLE_REGEX = Regex("^[A-Za-z0-9._-]{3,30}$")
    private val CHANNEL_ID_REGEX = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val SLUG_REGEX = Regex("^[A-Za-z0-9._-]{2,64}$")

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com"
    )

    fun validate(
        rawInput: String,
        customDisplayName: String = "",
        existingIdentifiers: Set<String> = emptySet()
    ): YouTubeValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return YouTubeValidationResult.Invalid(YouTubeValidationError.EMPTY)
        }
        val cleanCustomLabel = customDisplayName.trim().take(60)

        // 1. Direct handle: @channelname
        if (trimmed.startsWith("@")) {
            val handleBody = trimmed.substring(1).trimEnd('/')
            if (!HANDLE_REGEX.matches(handleBody)) {
                return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
            }
            val identifier = "@${handleBody.lowercase(Locale.ROOT)}"
            if (identifier in existingIdentifiers.map { it.lowercase(Locale.ROOT) }) {
                return YouTubeValidationResult.Invalid(YouTubeValidationError.DUPLICATE)
            }
            return YouTubeValidationResult.Valid(
                ParsedYouTubeChannel(
                    channelIdentifier = identifier,
                    identifierType = YouTubeIdentifierType.HANDLE,
                    displayName = cleanCustomLabel.ifBlank { handleBody },
                    channelUrl = "https://www.youtube.com/@$handleBody"
                )
            )
        }

        // 2. Direct canonical channel ID: UC + 22 chars
        if (CHANNEL_ID_REGEX.matches(trimmed)) {
            val identifier = trimmed
            if (existingIdentifiers.any { it.equals(identifier, ignoreCase = false) }) {
                return YouTubeValidationResult.Invalid(YouTubeValidationError.DUPLICATE)
            }
            return YouTubeValidationResult.Valid(
                ParsedYouTubeChannel(
                    channelIdentifier = identifier,
                    identifierType = YouTubeIdentifierType.CHANNEL_ID,
                    displayName = cleanCustomLabel.ifBlank { identifier },
                    channelUrl = "https://www.youtube.com/channel/$identifier"
                )
            )
        }

        // 3. URL parsing (accept with or without https:// scheme)
        val hasScheme = trimmed.contains("://")
        val looksLikeUrl = hasScheme ||
            trimmed.contains("youtube.com", ignoreCase = true) ||
            trimmed.contains("youtu.be", ignoreCase = true) ||
            trimmed.contains(".")
        if (!looksLikeUrl) {
            return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
        }

        val withScheme = if (hasScheme) trimmed else "https://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull()
            ?: return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)

        if (host == "youtu.be" || host == "www.youtu.be") {
            return YouTubeValidationResult.Invalid(YouTubeValidationError.VIDEO_OR_SHORTS_URL)
        }
        if (host !in YOUTUBE_HOSTS) {
            return YouTubeValidationResult.Invalid(YouTubeValidationError.NOT_YOUTUBE_DOMAIN)
        }

        val segments = (uri.path ?: "")
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (segments.isEmpty()) {
            return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
        }

        val first = segments[0]
        val firstLower = first.lowercase(Locale.ROOT)
        if (firstLower in setOf("watch", "shorts", "playlist", "live", "embed", "feed", "results", "clip")) {
            return YouTubeValidationResult.Invalid(YouTubeValidationError.VIDEO_OR_SHORTS_URL)
        }

        val parsed = when {
            first.startsWith("@") -> {
                val handleBody = first.substring(1)
                if (!HANDLE_REGEX.matches(handleBody)) {
                    return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
                }
                ParsedYouTubeChannel(
                    channelIdentifier = "@${handleBody.lowercase(Locale.ROOT)}",
                    identifierType = YouTubeIdentifierType.HANDLE,
                    displayName = cleanCustomLabel.ifBlank { handleBody },
                    channelUrl = "https://www.youtube.com/@$handleBody"
                )
            }

            firstLower == "channel" && segments.size >= 2 -> {
                val channelId = segments[1]
                if (!CHANNEL_ID_REGEX.matches(channelId)) {
                    return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
                }
                ParsedYouTubeChannel(
                    channelIdentifier = channelId,
                    identifierType = YouTubeIdentifierType.CHANNEL_ID,
                    displayName = cleanCustomLabel.ifBlank { channelId },
                    channelUrl = "https://www.youtube.com/channel/$channelId"
                )
            }

            firstLower == "c" && segments.size >= 2 -> {
                val slug = segments[1]
                if (!SLUG_REGEX.matches(slug)) {
                    return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
                }
                ParsedYouTubeChannel(
                    channelIdentifier = "c/${slug.lowercase(Locale.ROOT)}",
                    identifierType = YouTubeIdentifierType.CUSTOM_URL,
                    displayName = cleanCustomLabel.ifBlank { slug },
                    channelUrl = "https://www.youtube.com/c/$slug"
                )
            }

            firstLower == "user" && segments.size >= 2 -> {
                val username = segments[1]
                if (!SLUG_REGEX.matches(username)) {
                    return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
                }
                ParsedYouTubeChannel(
                    channelIdentifier = "user/${username.lowercase(Locale.ROOT)}",
                    identifierType = YouTubeIdentifierType.LEGACY_USER,
                    displayName = cleanCustomLabel.ifBlank { username },
                    channelUrl = "https://www.youtube.com/user/$username"
                )
            }

            else -> return YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT)
        }

        if (existingIdentifiers.any { it.equals(parsed.channelIdentifier, ignoreCase = true) }) {
            return YouTubeValidationResult.Invalid(YouTubeValidationError.DUPLICATE)
        }

        return YouTubeValidationResult.Valid(parsed)
    }

    /**
     * Normalizes a channel display name for strict full-string equality while preserving
     * word boundaries (spaces) and punctuation distinctions so similar channel names like
     * "Tech Daily" and "TechDaily" or "Tech Daily Clips" do NOT collide.
     */
    fun normalizeExactDisplayName(raw: String): String {
        return raw.trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
    }

    /**
     * Extracts a canonical YouTube channel ID (`UC` + 22 chars) if present as a standalone token
     * or inside a `/channel/UC...` URL, otherwise returns null.
     */
    fun extractChannelIdOrNull(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (CHANNEL_ID_REGEX.matches(trimmed)) return trimmed
        val match = Regex("(?:^|[\\s/=?&])(UC[A-Za-z0-9_-]{22})(?:$|[\\s/?&#])").find(trimmed)
        return match?.groupValues?.getOrNull(1)
    }

    /**
     * Extracts a canonical YouTube `@handle` if present as a standalone token or `/@handle` URL,
     * otherwise returns null.
     */
    fun extractHandleOrNull(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("@")) {
            val body = trimmed.substring(1).trimEnd('/')
            return if (HANDLE_REGEX.matches(body)) "@${body.lowercase(Locale.ROOT)}" else null
        }
        val match = Regex("(?:^|[\\s/])@([A-Za-z0-9._-]{3,30})(?:$|[\\s/?&#])").find(trimmed)
        val body = match?.groupValues?.getOrNull(1) ?: return null
        return "@${body.lowercase(Locale.ROOT)}"
    }

    /**
     * Legacy token normalizer retained for reference; YouTube Focus matching uses strict
     * ID -> handle -> [normalizeExactDisplayName] precedence instead of collapsing words.
     */
    fun normalizeMatchToken(raw: String): String {
        return raw.trim()
            .removePrefix("@")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]"), "")
    }
}

/**
 * Validates and normalizes website domains/URLs for Browser Focus allowlists and blocklists.
 */
object WebsiteValidator {

    private val LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val TLD_REGEX = Regex("^[a-z]{2,24}$")

    fun normalizeHostOrNull(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null

        val candidate = trimmed
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .lowercase(Locale.ROOT)
            .trimEnd('.')
            .removePrefix("www.")

        if (candidate.isEmpty() || candidate.length > 253) return null
        if (!candidate.contains('.')) return null

        val labels = candidate.split('.')
        if (labels.size < 2) return null
        if (labels.any { !LABEL_REGEX.matches(it) }) return null
        if (!TLD_REGEX.matches(labels.last())) return null

        return candidate
    }

    fun validate(
        rawInput: String,
        existingDomains: Set<String> = emptySet()
    ): WebsiteValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return WebsiteValidationResult.Invalid(WebsiteValidationError.EMPTY)
        }
        val normalized = normalizeHostOrNull(trimmed)
            ?: return WebsiteValidationResult.Invalid(WebsiteValidationError.INVALID_HOST)

        if (existingDomains.any { it.equals(normalized, ignoreCase = true) }) {
            return WebsiteValidationResult.Invalid(WebsiteValidationError.DUPLICATE)
        }
        return WebsiteValidationResult.Valid(normalized)
    }

    /**
     * Extracts a normalized host from a browser address bar string (which may omit scheme,
     * include a path, or include `m.` / `www.` prefixes). Returns null for non-URL search queries.
     */
    fun extractHostFromAddressBar(rawAddressBarText: String): String? {
        val trimmed = rawAddressBarText.trim()
        if (trimmed.isEmpty()) return null
        // Ignore obvious multi-word search queries typed into an omnibar
        if (trimmed.contains(' ')) return null
        // Ignore internal browser pages like chrome://, about:blank, edge://
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("about:") ||
            lower.startsWith("chrome://") ||
            lower.startsWith("edge://") ||
            lower.startsWith("brave://") ||
            lower.startsWith("moz-extension://") ||
            lower.startsWith("file://") ||
            lower.startsWith("content://")
        ) {
            return null
        }
        val host = normalizeHostOrNull(trimmed) ?: return null
        return host.removePrefix("m.")
    }

    /**
     * Returns true if [candidateHost] matches [ruleDomain] either exactly or as a subdomain.
     * Example: `old.reddit.com` matches `reddit.com`, while `notreddit.com` does NOT.
     */
    fun hostMatchesRule(candidateHost: String, ruleDomain: String): Boolean {
        val host = candidateHost.lowercase(Locale.ROOT).removePrefix("www.")
        val rule = ruleDomain.lowercase(Locale.ROOT).removePrefix("www.")
        if (host.isEmpty() || rule.isEmpty()) return false
        return host == rule || host.endsWith(".$rule")
    }
}
