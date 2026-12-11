package com.example.data.backup

import com.example.data.local.AppLimitEntity
import com.example.data.local.DailyUsageEntity
import com.example.data.local.ExcludedAppEntity
import com.example.data.local.IslePreferences
import com.example.data.local.IslePrefsState
import com.example.data.local.PlacedPieceEntity
import com.example.data.local.PlannedBlockEntity
import com.example.domain.IslandEconomy
import com.example.domain.IslandMapEngine
import com.example.domain.IsleDate
import com.example.domain.PlacementLayer
import com.example.ui.theme.AccentOption
import com.example.ui.theme.AppIconColorMode
import com.example.ui.theme.AutoBackupFrequency
import com.example.ui.theme.BackgroundStyle
import com.example.ui.theme.CheckStyle
import com.example.ui.theme.ColorThemePreset
import com.example.ui.theme.CompletionEffect
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LanguageMode
import com.example.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed interface BackupImportResult {
    data object Ok : BackupImportResult
    data object InvalidFile : BackupImportResult
    data object NewerVersion : BackupImportResult
    data object IoError : BackupImportResult
}

sealed interface BackupExportResult {
    data class Saved(
        val folderLabel: String,
        val fileName: String,
        val uriString: String
    ) : BackupExportResult

    data object Error : BackupExportResult
}

sealed interface AutoBackupRestoreResult {
    data class Restored(val result: BackupImportResult) : AutoBackupRestoreResult
    data object NoBackupFound : AutoBackupRestoreResult
}

/**
 * Non-secret preferences restored from a backup file.
 * Deliberately excludes App Lock, Focus Session state/history, and Vacation lock state.
 */
data class RestoredBackupPrefs(
    val dailyGoalMinutes: Int,
    val weekStartsMonday: Boolean,
    val profileName: String,
    val bankedEnergy: Int,
    val coins: Int,
    val islandExpansionRing: Int,
    val designStyle: DesignStyle,
    val themeMode: ThemeMode,
    val accentOption: AccentOption,
    val backgroundStyle: BackgroundStyle,
    val languageMode: LanguageMode,
    val colorThemePreset: ColorThemePreset,
    val checkStyle: CheckStyle,
    val dayStartHour: Int,
    val completionEffect: CompletionEffect,
    val soundOnComplete: Boolean,
    val focusEnabled: Boolean,
    val focusGoalMinutes: Int,
    val showQuotes: Boolean,
    val customQuote: String,
    val autoBackupFrequency: AutoBackupFrequency,
    val customAccentColorArgb: Int,
    val appIconColorMode: AppIconColorMode
)

data class ParsedBackup(
    val version: Int,
    val prefs: RestoredBackupPrefs?,
    val dailyUsage: List<DailyUsageEntity>?,
    val excludedApps: List<ExcludedAppEntity>?,
    val appLimits: List<AppLimitEntity>?,
    val placedPieces: List<PlacedPieceEntity>?,
    val plannedBlocks: List<PlannedBlockEntity>?,
    val profileAvatarBytes: ByteArray? = null
)

sealed interface BackupParseOutcome {
    data class Valid(val backup: ParsedBackup) : BackupParseOutcome
    data object InvalidFile : BackupParseOutcome
    data object NewerVersion : BackupParseOutcome
}

object BackupJsonCodec {

    const val APP_IDENTIFIER = "Build"
    const val MIN_SUPPORTED_VERSION = 1
    const val CURRENT_VERSION = 4

    fun formatIsoUtc(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }

    /**
     * Serializes offline backup JSON (schema version 4) with `createdAt` and per-table `counts`.
     * Secrets (App Lock, Focus Session state/history) and Vacation lock flags are intentionally omitted.
     */
    const val MAX_PROFILE_AVATAR_BYTES = 150 * 1024

    fun encode(
        prefs: IslePrefsState,
        dailyUsage: List<DailyUsageEntity>,
        excludedApps: List<ExcludedAppEntity>,
        appLimits: List<AppLimitEntity>,
        placedPieces: List<PlacedPieceEntity>,
        plannedBlocks: List<PlannedBlockEntity>,
        createdAtEpochMs: Long = System.currentTimeMillis(),
        usageDiagnostics: JSONObject? = null,
        profileAvatarBytes: ByteArray? = null
    ): String {
        val root = JSONObject().apply {
            put("app", APP_IDENTIFIER)
            put("version", CURRENT_VERSION)
            put("createdAt", formatIsoUtc(createdAtEpochMs))
            put("counts", JSONObject().apply {
                put("dailyUsage", dailyUsage.size)
                put("excludedApps", excludedApps.size)
                put("appLimits", appLimits.size)
                put("placedPieces", placedPieces.size)
                put("plannedBlocks", plannedBlocks.size)
            })
            put("prefs", JSONObject().apply {
                put("dailyGoalMinutes", prefs.dailyGoalMinutes)
                put("weekStartsMonday", prefs.weekStartsMonday)
                put("profileName", prefs.profileName)
                put("bankedEnergy", prefs.bankedEnergy)
                put("coins", prefs.coins)
                put("islandExpansionRing", prefs.islandExpansionRing)
                put("designStyle", prefs.designStyle.name)
                put("themeMode", prefs.themeMode.name)
                put("colorThemePreset", prefs.colorThemePreset.name)
                put("accentOption", prefs.accentOption.name)
                put("customAccentColorArgb", prefs.customAccentColorArgb)
                put("appIconColorMode", prefs.appIconColorMode.name)
                put("backgroundStyle", prefs.backgroundStyle.name)
                put("checkStyle", prefs.checkStyle.name)
                put("languageMode", prefs.languageMode.name)
                put("dayStartHour", prefs.dayStartHour)
                put("completionEffect", prefs.completionEffect.name)
                put("soundOnComplete", prefs.soundOnComplete)
                put("focusEnabled", prefs.focusEnabled)
                put("focusGoalMinutes", prefs.focusGoalMinutes)
                put("showQuotes", prefs.showQuotes)
                put("customQuote", prefs.customQuote)
                put("autoBackupFrequency", prefs.autoBackupFrequency.name)
            })
            put("dailyUsage", JSONArray().apply {
                dailyUsage.forEach { d ->
                    put(JSONObject().apply {
                        put("dateIso", d.dateIso)
                        put("screenTimeMinutes", d.screenTimeMinutes)
                        put("goalMinutes", d.goalMinutes)
                        put("energyRemaining", d.energyRemaining)
                        put("coinsEarned", d.coinsEarned)
                        put("isUnderGoal", d.isUnderGoal)
                        put("isVacation", d.isVacation)
                        put("isFinalized", d.isFinalized)
                        put("topAppsSummary", d.topAppsSummary)
                    })
                }
            })
            put("excludedApps", JSONArray().apply {
                excludedApps.forEach { a ->
                    put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("appLabel", a.appLabel)
                    })
                }
            })
            put("appLimits", JSONArray().apply {
                appLimits.forEach { l ->
                    put(JSONObject().apply {
                        put("packageName", l.packageName)
                        put("appLabel", l.appLabel)
                        put("limitMinutes", l.limitMinutes)
                    })
                }
            })
            put("placedPieces", JSONArray().apply {
                placedPieces.forEach { p ->
                    put(JSONObject().apply {
                        put("itemId", p.itemId)
                        put("layer", p.layer)
                        put("gx", p.gx)
                        put("gy", p.gy)
                        put("footprintW", p.footprintW)
                        put("footprintH", p.footprintH)
                        put("flipped", p.flipped)
                        put("isStarter", p.isStarter)
                        put("coinCostPaid", p.coinCostPaid)
                    })
                }
            })
            put("plannedBlocks", JSONArray().apply {
                plannedBlocks.forEach { b ->
                    put(JSONObject().apply {
                        put("title", b.title)
                        put("dateIso", b.dateIso)
                        put("startMinutesOfDay", b.startMinutesOfDay)
                        put("durationMinutes", b.durationMinutes)
                        put("categoryName", b.categoryName)
                        put("completedDatesCsv", b.completedDatesCsv)
                    })
                }
            })
            if (profileAvatarBytes != null &&
                profileAvatarBytes.isNotEmpty() &&
                profileAvatarBytes.size <= MAX_PROFILE_AVATAR_BYTES
            ) {
                put("profileAvatarBase64", encodeBase64(profileAvatarBytes))
            }
            if (usageDiagnostics != null) {
                put("usageDiagnostics", usageDiagnostics)
            }
        }
        return root.toString(2)
    }

    /**
     * Strictly validates a backup JSON string and builds all restored objects in memory
     * before any database or preference writes occur.
     */
    fun parseAndValidate(jsonText: String): BackupParseOutcome {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return BackupParseOutcome.InvalidFile

        val root = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: return BackupParseOutcome.InvalidFile

        val appVal = root.opt("app")
        if (appVal !is String || appVal != APP_IDENTIFIER) {
            return BackupParseOutcome.InvalidFile
        }

        val version = strictInt(root, "version") ?: return BackupParseOutcome.InvalidFile
        if (version > CURRENT_VERSION) {
            return BackupParseOutcome.NewerVersion
        }
        if (version < MIN_SUPPORTED_VERSION) {
            return BackupParseOutcome.InvalidFile
        }

        val countsObj: JSONObject? = if (root.has("counts") && !root.isNull("counts")) {
            root.opt("counts") as? JSONObject ?: return BackupParseOutcome.InvalidFile
        } else {
            null
        }

        val prefs: RestoredBackupPrefs? = if (root.has("prefs") && !root.isNull("prefs")) {
            val pObj = root.opt("prefs") as? JSONObject ?: return BackupParseOutcome.InvalidFile
            parsePrefs(pObj) ?: return BackupParseOutcome.InvalidFile
        } else {
            null
        }

        val dailyUsage = parseTableArray(root, "dailyUsage", countsObj) { o ->
            val iso = strictString(o, "dateIso")?.trim()
            if (iso.isNullOrBlank() || IsleDate.parse(iso) == null) return@parseTableArray null
            val screenTime = strictIntOrDefault(o, "screenTimeMinutes", 0) ?: return@parseTableArray null
            val goal = strictIntOrDefault(o, "goalMinutes", 180) ?: return@parseTableArray null
            val energy = strictIntOrDefault(o, "energyRemaining", 0) ?: return@parseTableArray null
            val coins = strictIntOrDefault(o, "coinsEarned", 0) ?: return@parseTableArray null
            val underGoal = strictBoolOrDefault(o, "isUnderGoal", false) ?: return@parseTableArray null
            val isVac = strictBoolOrDefault(o, "isVacation", false) ?: return@parseTableArray null
            val isFin = strictBoolOrDefault(o, "isFinalized", true) ?: return@parseTableArray null
            val summary = strictStringOrDefault(o, "topAppsSummary", "") ?: return@parseTableArray null
            DailyUsageEntity(
                dateIso = iso,
                screenTimeMinutes = screenTime.coerceAtLeast(0),
                goalMinutes = goal.coerceIn(
                    IslePreferences.MIN_DAILY_LIMIT_MINUTES,
                    IslePreferences.MAX_DAILY_LIMIT_MINUTES
                ),
                energyRemaining = energy.coerceAtLeast(0),
                coinsEarned = coins.coerceAtLeast(0),
                isUnderGoal = underGoal,
                isVacation = isVac,
                isFinalized = isFin,
                topAppsSummary = summary
            )
        } ?: return BackupParseOutcome.InvalidFile

        val excludedApps = parseTableArray(root, "excludedApps", countsObj) { o ->
            val pkg = strictString(o, "packageName")?.trim()
            if (pkg.isNullOrBlank()) return@parseTableArray null
            val label = strictStringOrDefault(o, "appLabel", pkg) ?: return@parseTableArray null
            ExcludedAppEntity(packageName = pkg, appLabel = label)
        } ?: return BackupParseOutcome.InvalidFile

        val appLimits = parseTableArray(root, "appLimits", countsObj) { o ->
            val pkg = strictString(o, "packageName")?.trim()
            if (pkg.isNullOrBlank()) return@parseTableArray null
            val label = strictStringOrDefault(o, "appLabel", pkg) ?: return@parseTableArray null
            val limit = strictIntOrDefault(o, "limitMinutes", 60) ?: return@parseTableArray null
            AppLimitEntity(
                packageName = pkg,
                appLabel = label,
                limitMinutes = limit.coerceIn(1, 480)
            )
        } ?: return BackupParseOutcome.InvalidFile

        val placedPieces = parseTableArray(root, "placedPieces", countsObj) { o ->
            val itemId = strictString(o, "itemId")?.trim()
            if (itemId.isNullOrBlank()) return@parseTableArray null
            val layerRaw = strictStringOrDefault(o, "layer", PlacementLayer.TERRAIN.name)
                ?: return@parseTableArray null
            val gx = strictInt(o, "gx") ?: return@parseTableArray null
            val gy = strictInt(o, "gy") ?: return@parseTableArray null
            if (!IslandMapEngine.isInsideGrid(gx, gy)) return@parseTableArray null
            val fw = strictIntOrDefault(o, "footprintW", 1) ?: return@parseTableArray null
            val fh = strictIntOrDefault(o, "footprintH", 1) ?: return@parseTableArray null
            val flipped = strictBoolOrDefault(o, "flipped", false) ?: return@parseTableArray null
            val isStarter = strictBoolOrDefault(o, "isStarter", false) ?: return@parseTableArray null
            val coinCost = strictIntOrDefault(o, "coinCostPaid", 0) ?: return@parseTableArray null
            PlacedPieceEntity(
                itemId = itemId,
                layer = if (layerRaw == PlacementLayer.OBJECT.name) {
                    PlacementLayer.OBJECT.name
                } else {
                    PlacementLayer.TERRAIN.name
                },
                gx = gx,
                gy = gy,
                footprintW = fw.coerceIn(1, 4),
                footprintH = fh.coerceIn(1, 4),
                flipped = flipped,
                isStarter = isStarter,
                coinCostPaid = coinCost.coerceAtLeast(0)
            )
        } ?: return BackupParseOutcome.InvalidFile

        val plannedBlocks = parseTableArray(root, "plannedBlocks", countsObj) { o ->
            val title = strictString(o, "title")?.trim()
            if (title.isNullOrBlank()) return@parseTableArray null
            val dateIso = strictStringOrDefault(o, "dateIso", "") ?: return@parseTableArray null
            val startMinutes = strictIntOrDefault(o, "startMinutesOfDay", -1) ?: return@parseTableArray null
            val duration = strictIntOrDefault(o, "durationMinutes", 30) ?: return@parseTableArray null
            val category = strictStringOrDefault(o, "categoryName", "OTHER") ?: return@parseTableArray null
            val completedCsv = strictStringOrDefault(o, "completedDatesCsv", "") ?: return@parseTableArray null
            PlannedBlockEntity(
                title = title,
                dateIso = dateIso,
                startMinutesOfDay = startMinutes,
                durationMinutes = duration.coerceIn(5, 360),
                categoryName = category,
                completedDatesCsv = completedCsv
            )
        } ?: return BackupParseOutcome.InvalidFile

        // Must have at least one valid section (prefs or a table)
        if (prefs == null &&
            dailyUsage.value == null &&
            excludedApps.value == null &&
            appLimits.value == null &&
            placedPieces.value == null &&
            plannedBlocks.value == null
        ) {
            return BackupParseOutcome.InvalidFile
        }

        // Optional profile avatar (Base64 JPEG, capped at 150 KB). Ignore invalid/oversized avatar without aborting backup.
        val profileAvatarBytes: ByteArray? = if (root.has("profileAvatarBase64") && !root.isNull("profileAvatarBase64")) {
            val raw = root.opt("profileAvatarBase64") as? String
            if (raw != null && raw.isNotBlank() && raw.length <= MAX_PROFILE_AVATAR_BYTES * 2) {
                decodeBase64(raw)?.takeIf { it.isNotEmpty() && it.size <= MAX_PROFILE_AVATAR_BYTES }
            } else {
                null
            }
        } else {
            null
        }

        return BackupParseOutcome.Valid(
            ParsedBackup(
                version = version,
                prefs = prefs,
                dailyUsage = dailyUsage.value,
                excludedApps = excludedApps.value,
                appLimits = appLimits.value,
                placedPieces = placedPieces.value,
                plannedBlocks = plannedBlocks.value,
                profileAvatarBytes = profileAvatarBytes
            )
        )
    }

    private data class OptionalTable<T>(val value: List<T>?)

    private fun <T> parseTableArray(
        root: JSONObject,
        key: String,
        countsObj: JSONObject?,
        itemParser: (JSONObject) -> T?
    ): OptionalTable<T>? {
        val expectedCount: Int? = if (countsObj != null && countsObj.has(key) && !countsObj.isNull(key)) {
            val c = strictInt(countsObj, key) ?: return null
            if (c < 0) return null
            c
        } else {
            null
        }

        if (!root.has(key) || root.isNull(key)) {
            if (expectedCount != null && expectedCount > 0) return null
            return OptionalTable(null)
        }

        val arr = root.opt(key) as? JSONArray ?: return null
        if (expectedCount != null && arr.length() != expectedCount) {
            return null
        }

        val items = ArrayList<T>(arr.length())
        for (i in 0 until arr.length()) {
            val elem = arr.opt(i) as? JSONObject ?: return null
            val parsed = itemParser(elem) ?: return null
            items.add(parsed)
        }
        if (expectedCount != null && items.size != expectedCount) {
            return null
        }
        return OptionalTable(items)
    }

    private fun parsePrefs(pObj: JSONObject): RestoredBackupPrefs? {
        val dailyGoal = strictIntOrDefault(pObj, "dailyGoalMinutes", 180) ?: return null
        val weekStartsMonday = strictBoolOrDefault(pObj, "weekStartsMonday", false) ?: return null
        val profileName = strictStringOrDefault(pObj, "profileName", "") ?: return null
        val bankedEnergy = strictIntOrDefault(pObj, "bankedEnergy", 0) ?: return null
        val coins = strictIntOrDefault(pObj, "coins", 0) ?: return null
        val ring = strictIntOrDefault(pObj, "islandExpansionRing", 0) ?: return null
        val dayStartHour = strictIntOrDefault(pObj, "dayStartHour", 0) ?: return null
        val soundOnComplete = strictBoolOrDefault(pObj, "soundOnComplete", true) ?: return null
        val focusEnabled = strictBoolOrDefault(pObj, "focusEnabled", true) ?: return null
        val focusGoal = strictIntOrDefault(pObj, "focusGoalMinutes", 25) ?: return null
        val showQuotes = strictBoolOrDefault(pObj, "showQuotes", true) ?: return null
        val customQuote = strictStringOrDefault(pObj, "customQuote", "") ?: return null
        val customAccent = strictIntOrDefault(pObj, "customAccentColorArgb", 0) ?: return null

        val designStyleRaw = strictStringOrDefault(pObj, "designStyle", DesignStyle.CLASSIC.name) ?: return null
        val themeModeRaw = strictStringOrDefault(pObj, "themeMode", ThemeMode.DARK.name) ?: return null
        val accentRaw = strictStringOrDefault(pObj, "accentOption", AccentOption.LAVENDER.name) ?: return null
        val bgRaw = strictStringOrDefault(pObj, "backgroundStyle", BackgroundStyle.SOLID.name) ?: return null
        val langRaw = strictStringOrDefault(pObj, "languageMode", LanguageMode.SYSTEM.name) ?: return null
        val presetRaw = strictStringOrDefault(pObj, "colorThemePreset", ColorThemePreset.BUILD.name) ?: return null
        val checkRaw = strictStringOrDefault(pObj, "checkStyle", CheckStyle.SQUARE.name) ?: return null
        val effectRaw = strictStringOrDefault(pObj, "completionEffect", CompletionEffect.CONFETTI.name) ?: return null
        val autoFreqRaw = strictStringOrDefault(pObj, "autoBackupFrequency", AutoBackupFrequency.OFF.name) ?: return null
        val iconModeRaw = strictStringOrDefault(pObj, "appIconColorMode", AppIconColorMode.DEFAULT.name) ?: return null

        return RestoredBackupPrefs(
            dailyGoalMinutes = dailyGoal.coerceIn(
                IslePreferences.MIN_DAILY_LIMIT_MINUTES,
                IslePreferences.MAX_DAILY_LIMIT_MINUTES
            ),
            weekStartsMonday = weekStartsMonday,
            profileName = profileName,
            bankedEnergy = bankedEnergy.coerceAtLeast(0),
            coins = coins.coerceAtLeast(0),
            islandExpansionRing = ring.coerceIn(0, IslandEconomy.MAX_EXPANSION_RING),
            designStyle = enumSafe(designStyleRaw, DesignStyle.CLASSIC),
            themeMode = enumSafe(themeModeRaw, ThemeMode.DARK),
            accentOption = enumSafe(accentRaw, AccentOption.LAVENDER),
            backgroundStyle = enumSafe(bgRaw, BackgroundStyle.SOLID),
            languageMode = enumSafe(langRaw, LanguageMode.SYSTEM),
            colorThemePreset = enumSafe(presetRaw, ColorThemePreset.BUILD),
            checkStyle = enumSafe(checkRaw, CheckStyle.SQUARE),
            dayStartHour = dayStartHour.coerceIn(0, 6),
            completionEffect = enumSafe(effectRaw, CompletionEffect.CONFETTI),
            soundOnComplete = soundOnComplete,
            focusEnabled = focusEnabled,
            focusGoalMinutes = focusGoal.coerceIn(0, IslePreferences.MAX_FOCUS_TIMER_MINUTES),
            showQuotes = showQuotes,
            customQuote = customQuote,
            autoBackupFrequency = enumSafe(autoFreqRaw, AutoBackupFrequency.OFF),
            customAccentColorArgb = customAccent,
            appIconColorMode = enumSafe(iconModeRaw, AppIconColorMode.DEFAULT)
        )
    }

    private fun strictInt(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return when (val v = obj.opt(key)) {
            is Int -> v
            is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else null
            is Number -> {
                val d = v.toDouble()
                if (d % 1.0 == 0.0 && d in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) {
                    d.toInt()
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private fun strictIntOrDefault(obj: JSONObject, key: String, default: Int): Int? {
        if (!obj.has(key) || obj.isNull(key)) return default
        return strictInt(obj, key)
    }

    private fun strictBoolOrDefault(obj: JSONObject, key: String, default: Boolean): Boolean? {
        if (!obj.has(key) || obj.isNull(key)) return default
        return obj.opt(key) as? Boolean
    }

    private fun strictString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.opt(key) as? String
    }

    private fun strictStringOrDefault(obj: JSONObject, key: String, default: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return default
        return obj.opt(key) as? String
    }

    private inline fun <reified T : Enum<T>> enumSafe(raw: String, fallback: T): T =
        runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)

    private const val B64_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    internal fun encodeBase64(bytes: ByteArray): String {
        val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
            val rem = bytes.size - i
            sb.append(B64_ALPHABET[(b0 ushr 2) and 0x3F])
            sb.append(B64_ALPHABET[((b0 and 0x03) shl 4) or ((b1 ushr 4) and 0x0F)])
            sb.append(if (rem > 1) B64_ALPHABET[((b1 and 0x0F) shl 2) or ((b2 ushr 6) and 0x03)] else '=')
            sb.append(if (rem > 2) B64_ALPHABET[b2 and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    internal fun decodeBase64(input: String): ByteArray? {
        val clean = input.filter { !it.isWhitespace() }
        if (clean.isEmpty() || clean.length % 4 != 0) return null
        val out = ByteArray((clean.length / 4) * 3)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = b64Val(clean[i])
            val c1 = b64Val(clean[i + 1])
            val c2Char = clean[i + 2]
            val c3Char = clean[i + 3]
            if (c0 < 0 || c1 < 0) return null
            val c2 = if (c2Char == '=') -2 else b64Val(c2Char)
            val c3 = if (c3Char == '=') -2 else b64Val(c3Char)
            if (c2 == -1 || c3 == -1) return null
            if (c2 == -2 && c3 != -2) return null

            out[outIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (c2 >= 0) {
                out[outIdx++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
                if (c3 >= 0) {
                    out[outIdx++] = (((c2 and 0x03) shl 6) or c3).toByte()
                }
            }
            i += 4
        }
        return out.copyOf(outIdx)
    }

    private fun b64Val(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch.code - 'A'.code
        in 'a'..'z' -> ch.code - 'a'.code + 26
        in '0'..'9' -> ch.code - '0'.code + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }
}
