package com.example.domain.focused

/**
 * Operational status displayed across Focused Content overview and platform cards.
 * Never reports [ACTIVE] unless enforcement is genuinely enabled, permitted, connected,
 * and supported on the current device.
 */
enum class FocusedContentStatus {
    ACTIVE,
    INACTIVE,
    PERMISSION_REQUIRED,
    UNSUPPORTED,
    SERVICE_UNAVAILABLE
}

enum class YouTubeIdentifierType {
    HANDLE,
    CHANNEL_ID,
    CUSTOM_URL,
    LEGACY_USER;

    companion object {
        fun fromStored(raw: String): YouTubeIdentifierType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HANDLE
    }
}

enum class BrowserFilterMode {
    BLOCKLIST,
    ALLOWLIST;

    companion object {
        fun fromStored(raw: String?): BrowserFilterMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BLOCKLIST
    }
}

enum class WebsiteListType {
    ALLOWLIST,
    BLOCKLIST;

    companion object {
        fun fromStored(raw: String): WebsiteListType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BLOCKLIST
    }
}

enum class SocialPlatform(
    val packageNames: List<String>,
    val primaryPackage: String,
    val displayName: String,
    val featureLabel: String
) {
    INSTAGRAM(
        packageNames = listOf("com.instagram.android"),
        primaryPackage = "com.instagram.android",
        displayName = "Instagram",
        featureLabel = "Reels"
    ),
    FACEBOOK(
        packageNames = listOf("com.facebook.katana", "com.facebook.lite"),
        primaryPackage = "com.facebook.katana",
        displayName = "Facebook",
        featureLabel = "Reels"
    ),
    SNAPCHAT(
        packageNames = listOf("com.snapchat.android"),
        primaryPackage = "com.snapchat.android",
        displayName = "Snapchat",
        featureLabel = "Spotlight"
    );

    companion object {
        fun fromPackage(packageName: String): SocialPlatform? =
            entries.firstOrNull { platform ->
                platform.packageNames.any { it.equals(packageName, ignoreCase = true) }
            }
    }
}

data class PlatformInstallInfo(
    val packageName: String,
    val displayName: String,
    val isInstalled: Boolean,
    val versionName: String = ""
)

data class SupportedBrowserSpec(
    val packageName: String,
    val displayName: String,
    val urlBarViewIds: List<String>
)

data class SupportedBrowserStatus(
    val spec: SupportedBrowserSpec,
    val isInstalled: Boolean,
    val versionName: String = ""
)

data class FocusedContentSettings(
    val youtubeEnabled: Boolean = false,
    val youtubeBlockShorts: Boolean = true,
    val youtubeApprovedChannelsOnly: Boolean = false,
    val socialEnabled: Boolean = false,
    val instagramBlockReels: Boolean = false,
    val facebookBlockReels: Boolean = false,
    val snapchatBlockSpotlight: Boolean = false,
    val browserEnabled: Boolean = false,
    val browserMode: BrowserFilterMode = BrowserFilterMode.BLOCKLIST,
    val accessibilityExplained: Boolean = false
) {
    val hasAnyCategoryEnabled: Boolean
        get() = youtubeEnabled || socialEnabled || browserEnabled

    val hasAnyEffectiveRuleConfigured: Boolean
        get() = (youtubeEnabled && (youtubeBlockShorts || youtubeApprovedChannelsOnly)) ||
            (socialEnabled && (instagramBlockReels || facebookBlockReels || snapchatBlockSpotlight)) ||
            browserEnabled
}

data class FocusedContentEnvironment(
    val isAccessibilityEnabledInSettings: Boolean = false,
    val isAccessibilityServiceConnected: Boolean = false,
    val youtubeInstall: PlatformInstallInfo = PlatformInstallInfo(
        packageName = YOUTUBE_PACKAGE,
        displayName = "YouTube",
        isInstalled = false
    ),
    val socialInstalls: Map<SocialPlatform, PlatformInstallInfo> = SocialPlatform.entries.associateWith {
        PlatformInstallInfo(
            packageName = it.primaryPackage,
            displayName = it.displayName,
            isInstalled = false
        )
    },
    val supportedBrowsers: List<SupportedBrowserStatus> = emptyList()
) {
    val installedBrowsers: List<SupportedBrowserStatus>
        get() = supportedBrowsers.filter { it.isInstalled }

    val hasAnySupportedBrowserInstalled: Boolean
        get() = installedBrowsers.isNotEmpty()

    companion object {
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    }
}
