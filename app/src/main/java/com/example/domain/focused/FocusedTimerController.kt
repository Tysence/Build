package com.example.domain.focused

/**
 * Pure Kotlin monotonic watch-session tracker for Focused Content category allowance timers.
 *
 * Design guarantees:
 * 1. **Content-watch-only accounting**: Tracks active elapsed time strictly while restricted content
 *    is verified in the foreground (or active restricted YouTube PiP). Leaving restricted content,
 *    switching tabs to safe screens, locking the phone, pulling down notification shade/recents, or
 *    switching apps immediately pauses and preserves exact remaining time.
 * 2. **Single-active-timer invariant**: At most one [FocusedContentCategory] runs at any moment;
 *    switching from one restricted category to another automatically pauses the previous category
 *    first with zero overlap.
 * 3. **Monotonic clock immunity**: Uses `nowElapsedMs` (`SystemClock.elapsedRealtime()`) for all
 *    consumed-time deltas so wall-clock jumps (NTP sync, timezone changes, DST, manual time edits)
 *    never prematurely expire or inflate a watch allowance.
 * 4. **Zero-allocation, thread-confined or synchronized** so accessibility callbacks never allocate
 *    competing coroutines or timers.
 */
class FocusedTimerController {

    data class ActiveRunAnchor(
        val category: FocusedContentCategory,
        val startedElapsedMs: Long,
        val initialRemainingMs: Long,
        val dateIso: String = ""
    )

    data class DetectionResult(
        val allowWatching: Boolean,
        val updatedSettings: FocusedContentSettings,
        val startedCategory: FocusedContentCategory? = null,
        val pausedCategories: Map<FocusedContentCategory, Long> = emptyMap(),
        val expiredCategory: FocusedContentCategory? = null,
        val reanchoredCategory: FocusedContentCategory? = null,
        val resetCategories: Set<FocusedContentCategory> = emptySet(),
        val nextExpiryDelayMs: Long? = null
    )

    data class PauseResult(
        val updatedSettings: FocusedContentSettings,
        val pausedCategories: Map<FocusedContentCategory, Long> = emptyMap(),
        val expiredCategories: Set<FocusedContentCategory> = emptySet(),
        val resetCategories: Set<FocusedContentCategory> = emptySet()
    ) {
        val changed: Boolean
            get() = pausedCategories.isNotEmpty() ||
                expiredCategories.isNotEmpty() ||
                resetCategories.isNotEmpty()
    }

    data class ExpiryCheckResult(
        val updatedSettings: FocusedContentSettings,
        val expiredCategories: Set<FocusedContentCategory> = emptySet(),
        val reanchoredCategories: Map<FocusedContentCategory, Long> = emptyMap(),
        val resetCategories: Set<FocusedContentCategory> = emptySet(),
        val nextExpiryDelayMs: Long? = null
    )

    private var anchor: ActiveRunAnchor? = null

    @Synchronized
    fun activeRunningCategory(): FocusedContentCategory? = anchor?.category

    @Synchronized
    fun hasActiveRun(): Boolean = anchor != null

    private fun normalizeDayAndStaleAnchorLocked(
        settings: FocusedContentSettings,
        nowWallMs: Long
    ): Pair<FocusedContentSettings, Set<FocusedContentCategory>> {
        val todayIso = FocusedContentSettings.localDateIsoAt(nowWallMs)
        val resetCats = LinkedHashSet<FocusedContentCategory>()
        for (cat in FocusedContentCategory.entries) {
            if (settings.isCategoryResetDueAt(cat, nowWallMs)) {
                resetCats.add(cat)
            }
        }
        val currentAnchor = anchor
        var clearedRunningAnchorCategory = false
        if (currentAnchor != null) {
            val anchorNewDay = currentAnchor.dateIso.isNotEmpty() && currentAnchor.dateIso != todayIso
            if (currentAnchor.category in resetCats || anchorNewDay) {
                resetCats.add(currentAnchor.category)
                anchor = null
                clearedRunningAnchorCategory = true
            }
        }
        var normalized = if (settings.hasAnyMidnightResetDueAt(nowWallMs)) {
            settings.withMidnightResetAt(nowWallMs)
        } else {
            settings
        }
        if (clearedRunningAnchorCategory && currentAnchor != null &&
            normalized.endAtMsFor(currentAnchor.category) > 0L
        ) {
            // Anchor carried an earlier day's run without a stored dateIso: clear cleanly for new day.
            normalized = normalized.withClearedOffCategory(currentAnchor.category)
        }
        return normalized to resetCats
    }

    /**
     * Synchronizes internal monotonic anchor with external settings updates (UI preset changes,
     * category toggles, midnight 12:00 AM rollovers, or initial load after process restart).
     */
    @Synchronized
    fun syncWithSettings(
        settings: FocusedContentSettings,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): FocusedContentSettings {
        val (dayNormalized, _) = normalizeDayAndStaleAnchorLocked(settings, nowWallMs)
        val currentAnchor = anchor
        if (currentAnchor != null) {
            val cat = currentAnchor.category
            val enabled = dayNormalized.isEnabledFor(cat)
            val budgetMs = dayNormalized.timerBudgetMillisFor(cat)
            val endAt = dayNormalized.endAtMsFor(cat)
            val exhausted = dayNormalized.isTimerExhaustedFor(cat)
            if (!enabled || budgetMs <= 0L || endAt <= 0L || exhausted) {
                anchor = null
            } else {
                // Re-anchor endAtMs monotonically if external prefs don't match true remaining.
                val trueRem = computeMonotonicRemainingLocked(currentAnchor, budgetMs, nowElapsedMs)
                if (trueRem <= 0L) {
                    anchor = null
                    return dayNormalized.withExpiredCategory(cat)
                }
            }
        }

        // If no anchor exists yet (e.g., service reconnected while a category was marked running),
        // establish an anchor bounded safely to the category's budget.
        if (anchor == null) {
            val runningCat = FocusedContentCategory.entries.firstOrNull { cat ->
                dayNormalized.timerPhaseAt(cat, nowWallMs) == FocusedCategoryTimerPhase.RUNNING
            }
            if (runningCat != null) {
                val budgetMs = dayNormalized.timerBudgetMillisFor(runningCat)
                val rem = (dayNormalized.endAtMsFor(runningCat) - nowWallMs).coerceIn(1L, budgetMs)
                anchor = ActiveRunAnchor(
                    category = runningCat,
                    startedElapsedMs = nowElapsedMs,
                    initialRemainingMs = rem,
                    dateIso = FocusedContentSettings.localDateIsoAt(nowWallMs)
                )
            }
        }
        return dayNormalized
    }

    /**
     * Evaluates or starts/resumes [category]'s watch allowance when restricted content belonging to
     * [category] is verified on screen.
     */
    @Synchronized
    fun onRestrictedContentObserved(
        settings: FocusedContentSettings,
        category: FocusedContentCategory,
        screenInteractiveAndUnlocked: Boolean,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): DetectionResult {
        val (dayNormalized, resetCats) = normalizeDayAndStaleAnchorLocked(settings, nowWallMs)
        if (!screenInteractiveAndUnlocked) {
            val paused = pauseAllLocked(dayNormalized, nowWallMs, nowElapsedMs, exceptCategory = null)
            return DetectionResult(
                allowWatching = false,
                updatedSettings = paused.updatedSettings,
                pausedCategories = paused.pausedCategories,
                resetCategories = resetCats + paused.resetCategories
            )
        }

        val currentAnchor = anchor
        if (currentAnchor != null && currentAnchor.category == category) {
            val budgetMs = dayNormalized.timerBudgetMillisFor(category)
            if (!dayNormalized.isEnabledFor(category) || budgetMs <= 0L || dayNormalized.isTimerExhaustedFor(category)) {
                anchor = null
                return DetectionResult(
                    allowWatching = false,
                    updatedSettings = dayNormalized,
                    resetCategories = resetCats
                )
            }
            val trueRemainingMs = computeMonotonicRemainingLocked(currentAnchor, budgetMs, nowElapsedMs)
            if (trueRemainingMs <= 0L) {
                anchor = null
                val expiredSettings = dayNormalized.withExpiredCategory(category)
                return DetectionResult(
                    allowWatching = false,
                    updatedSettings = expiredSettings,
                    expiredCategory = category,
                    resetCategories = resetCats
                )
            }
            val expectedEndAt = nowWallMs + trueRemainingMs
            val currentEndAt = dayNormalized.endAtMsFor(category)
            val wallDrifted = currentEndAt <= 0L || kotlin.math.abs(currentEndAt - expectedEndAt) > WALL_DRIFT_TOLERANCE_MS
            val reconciled = if (wallDrifted) {
                dayNormalized.withRunningWindow(category, endAtMs = expectedEndAt, remainingMs = trueRemainingMs)
            } else {
                dayNormalized
            }
            return DetectionResult(
                allowWatching = true,
                updatedSettings = reconciled,
                reanchoredCategory = if (wallDrifted) category else null,
                resetCategories = resetCats,
                nextExpiryDelayMs = trueRemainingMs
            )
        }

        // Different category (or none) currently anchored.
        return when (dayNormalized.timerPhaseAt(category, nowWallMs)) {
            FocusedCategoryTimerPhase.ARMED,
            FocusedCategoryTimerPhase.PAUSED -> {
                val pauseOthers = pauseAllLocked(dayNormalized, nowWallMs, nowElapsedMs, exceptCategory = category)
                val baseSettings = pauseOthers.updatedSettings
                val startedSettings = baseSettings.withTimerStartedAt(category, nowWallMs)
                val startedDurationMs = startedSettings.storedRemainingMsFor(category)
                    .coerceIn(1L, startedSettings.timerBudgetMillisFor(category))
                anchor = ActiveRunAnchor(
                    category = category,
                    startedElapsedMs = nowElapsedMs,
                    initialRemainingMs = startedDurationMs,
                    dateIso = FocusedContentSettings.localDateIsoAt(nowWallMs)
                )
                DetectionResult(
                    allowWatching = true,
                    updatedSettings = startedSettings,
                    startedCategory = category,
                    pausedCategories = pauseOthers.pausedCategories,
                    resetCategories = resetCats + pauseOthers.resetCategories,
                    nextExpiryDelayMs = startedDurationMs
                )
            }
            FocusedCategoryTimerPhase.RUNNING -> {
                val pauseOthers = pauseAllLocked(dayNormalized, nowWallMs, nowElapsedMs, exceptCategory = category)
                val budgetMs = dayNormalized.timerBudgetMillisFor(category)
                val rem = (dayNormalized.endAtMsFor(category) - nowWallMs).coerceIn(1L, budgetMs)
                anchor = ActiveRunAnchor(
                    category = category,
                    startedElapsedMs = nowElapsedMs,
                    initialRemainingMs = rem,
                    dateIso = FocusedContentSettings.localDateIsoAt(nowWallMs)
                )
                DetectionResult(
                    allowWatching = true,
                    updatedSettings = pauseOthers.updatedSettings,
                    pausedCategories = pauseOthers.pausedCategories,
                    resetCategories = resetCats + pauseOthers.resetCategories,
                    nextExpiryDelayMs = rem
                )
            }
            FocusedCategoryTimerPhase.OFF,
            FocusedCategoryTimerPhase.EXHAUSTED -> {
                val pauseOthers = pauseAllLocked(dayNormalized, nowWallMs, nowElapsedMs, exceptCategory = null)
                DetectionResult(
                    allowWatching = false,
                    updatedSettings = pauseOthers.updatedSettings,
                    pausedCategories = pauseOthers.pausedCategories,
                    resetCategories = resetCats + pauseOthers.resetCategories
                )
            }
        }
    }

    /**
     * Pauses [category] immediately if it is currently running, preserving exact monotonic remaining time.
     */
    @Synchronized
    fun pauseCategoryIfRunning(
        settings: FocusedContentSettings,
        category: FocusedContentCategory,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): PauseResult {
        val (dayNormalized, resetCats) = normalizeDayAndStaleAnchorLocked(settings, nowWallMs)
        if (category in resetCats) {
            return PauseResult(updatedSettings = dayNormalized, resetCategories = resetCats)
        }
        val currentAnchor = anchor
        if (currentAnchor != null && currentAnchor.category == category) {
            val res = pauseAnchoredCategoryLocked(dayNormalized, currentAnchor, nowElapsedMs)
            return res.copy(resetCategories = resetCats)
        }
        if (dayNormalized.endAtMsFor(category) > 0L) {
            val budgetMs = dayNormalized.timerBudgetMillisFor(category)
            val remaining = if (!dayNormalized.isEnabledFor(category) || budgetMs <= 0L) {
                0L
            } else {
                (dayNormalized.endAtMsFor(category) - nowWallMs).coerceIn(0L, budgetMs)
            }
            val res = applyPauseAmount(dayNormalized, category, remaining)
            return res.copy(resetCategories = resetCats)
        }
        return PauseResult(updatedSettings = dayNormalized, resetCategories = resetCats)
    }

    /**
     * Pauses all running category timers (except [exceptCategory], if supplied) with exact monotonic remaining time.
     */
    @Synchronized
    fun pauseAllRunning(
        settings: FocusedContentSettings,
        nowWallMs: Long,
        nowElapsedMs: Long,
        exceptCategory: FocusedContentCategory? = null
    ): PauseResult {
        val (dayNormalized, resetCats) = normalizeDayAndStaleAnchorLocked(settings, nowWallMs)
        val res = pauseAllLocked(dayNormalized, nowWallMs, nowElapsedMs, exceptCategory)
        return res.copy(resetCategories = resetCats + res.resetCategories)
    }

    /**
     * Reconciles wall-clock `endAtMs` after `ACTION_TIME_CHANGED` / `ACTION_TIMEZONE_CHANGED`
     * / 12:00 AM midnight date change without altering same-day monotonic watch time, and computes next expiry delay.
     */
    @Synchronized
    fun checkAndReconcileExpiry(
        settings: FocusedContentSettings,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): ExpiryCheckResult {
        val (dayNormalized, resetCats) = normalizeDayAndStaleAnchorLocked(settings, nowWallMs)
        var working = dayNormalized
        val expired = LinkedHashSet<FocusedContentCategory>()
        val reanchored = LinkedHashMap<FocusedContentCategory, Long>()
        var minDelayMs: Long? = null

        val currentAnchor = anchor
        if (currentAnchor != null) {
            val cat = currentAnchor.category
            val budgetMs = working.timerBudgetMillisFor(cat)
            if (!working.isEnabledFor(cat) || budgetMs <= 0L) {
                anchor = null
            } else {
                val trueRem = computeMonotonicRemainingLocked(currentAnchor, budgetMs, nowElapsedMs)
                if (trueRem <= EXPIRE_EARLY_TOLERANCE_MS) {
                    anchor = null
                    working = working.withExpiredCategory(cat)
                    expired.add(cat)
                } else {
                    val expectedEndAt = nowWallMs + trueRem
                    val existingEndAt = working.endAtMsFor(cat)
                    if (existingEndAt <= nowWallMs || kotlin.math.abs(existingEndAt - expectedEndAt) > WALL_DRIFT_TOLERANCE_MS) {
                        working = working.withRunningWindow(cat, endAtMs = expectedEndAt, remainingMs = trueRem)
                        reanchored[cat] = trueRem
                    }
                    minDelayMs = trueRem
                }
            }
        }

        // Also handle any un-anchored stale/expired entries cleanly.
        for (cat in FocusedContentCategory.entries) {
            if (cat == anchor?.category) continue
            val enabled = working.isEnabledFor(cat)
            val endAt = working.endAtMsFor(cat)
            if (enabled && endAt in 1L..nowWallMs) {
                working = working.withExpiredCategory(cat)
                expired.add(cat)
            } else if (!enabled && (endAt > 0L || working.storedRemainingMsFor(cat) > 0L || working.isTimerExhaustedFor(cat))) {
                working = working.withClearedOffCategory(cat)
                expired.add(cat)
            } else if (working.timerPhaseAt(cat, nowWallMs) == FocusedCategoryTimerPhase.RUNNING) {
                val delay = (endAt - nowWallMs).coerceAtLeast(1L)
                minDelayMs = minOfNullable(minDelayMs, delay)
            }
        }

        return ExpiryCheckResult(
            updatedSettings = working,
            expiredCategories = expired,
            reanchoredCategories = reanchored,
            resetCategories = resetCats,
            nextExpiryDelayMs = minDelayMs
        )
    }

    @Synchronized
    fun clearAnchor() {
        anchor = null
    }

    private fun pauseAllLocked(
        settings: FocusedContentSettings,
        nowWallMs: Long,
        nowElapsedMs: Long,
        exceptCategory: FocusedContentCategory?
    ): PauseResult {
        var working = settings
        val pausedMap = LinkedHashMap<FocusedContentCategory, Long>()
        val expiredSet = LinkedHashSet<FocusedContentCategory>()

        val currentAnchor = anchor
        if (currentAnchor != null && currentAnchor.category != exceptCategory) {
            val res = pauseAnchoredCategoryLocked(working, currentAnchor, nowElapsedMs)
            working = res.updatedSettings
            pausedMap.putAll(res.pausedCategories)
            expiredSet.addAll(res.expiredCategories)
        }

        for (cat in FocusedContentCategory.entries) {
            if (cat == exceptCategory || cat == currentAnchor?.category) continue
            if (working.endAtMsFor(cat) > 0L) {
                val budgetMs = working.timerBudgetMillisFor(cat)
                val remaining = if (!working.isEnabledFor(cat) || budgetMs <= 0L) {
                    0L
                } else {
                    (working.endAtMsFor(cat) - nowWallMs).coerceIn(0L, budgetMs)
                }
                val res = applyPauseAmount(working, cat, remaining)
                working = res.updatedSettings
                pausedMap.putAll(res.pausedCategories)
                expiredSet.addAll(res.expiredCategories)
            }
        }

        return PauseResult(
            updatedSettings = working,
            pausedCategories = pausedMap,
            expiredCategories = expiredSet
        )
    }

    private fun pauseAnchoredCategoryLocked(
        settings: FocusedContentSettings,
        currentAnchor: ActiveRunAnchor,
        nowElapsedMs: Long
    ): PauseResult {
        anchor = null
        val cat = currentAnchor.category
        val budgetMs = settings.timerBudgetMillisFor(cat)
        if (!settings.isEnabledFor(cat) || budgetMs <= 0L) {
            return PauseResult(
                updatedSettings = settings.withClearedOffCategory(cat),
                pausedCategories = mapOf(cat to 0L)
            )
        }
        val remaining = computeMonotonicRemainingLocked(currentAnchor, budgetMs, nowElapsedMs)
        return applyPauseAmount(settings, cat, remaining)
    }

    private fun applyPauseAmount(
        settings: FocusedContentSettings,
        category: FocusedContentCategory,
        remainingMs: Long
    ): PauseResult {
        val enabled = settings.isEnabledFor(category)
        val budgetMs = settings.timerBudgetMillisFor(category)
        if (!enabled || budgetMs <= 0L) {
            return PauseResult(
                updatedSettings = settings.withClearedOffCategory(category),
                pausedCategories = mapOf(category to 0L)
            )
        }
        val clamped = remainingMs.coerceIn(0L, budgetMs)
        return if (clamped <= 0L) {
            PauseResult(
                updatedSettings = settings.withExpiredCategory(category),
                expiredCategories = setOf(category)
            )
        } else {
            PauseResult(
                updatedSettings = settings.withPausedRemaining(category, clamped),
                pausedCategories = mapOf(category to clamped)
            )
        }
    }

    private fun computeMonotonicRemainingLocked(
        run: ActiveRunAnchor,
        budgetMs: Long,
        nowElapsedMs: Long
    ): Long {
        val consumedMs = (nowElapsedMs - run.startedElapsedMs).coerceAtLeast(0L)
        return (run.initialRemainingMs - consumedMs).coerceIn(0L, budgetMs)
    }

    private fun minOfNullable(a: Long?, b: Long): Long = if (a == null) b else minOf(a, b)

    companion object {
        private const val WALL_DRIFT_TOLERANCE_MS = 1_500L
        private const val EXPIRE_EARLY_TOLERANCE_MS = 50L
    }
}

internal fun FocusedContentSettings.withPausedRemaining(
    category: FocusedContentCategory,
    remainingMs: Long
): FocusedContentSettings {
    val safe = remainingMs.coerceIn(1L, timerBudgetMillisFor(category).coerceAtLeast(1L))
    return when (category) {
        FocusedContentCategory.YOUTUBE -> copy(
            youtubeEndAtMs = 0L,
            youtubeRemainingMs = safe,
            youtubeTimerExhausted = false
        )
        FocusedContentCategory.SOCIAL -> copy(
            socialEndAtMs = 0L,
            socialRemainingMs = safe,
            socialTimerExhausted = false
        )
        FocusedContentCategory.BROWSER -> copy(
            browserEndAtMs = 0L,
            browserRemainingMs = safe,
            browserTimerExhausted = false
        )
    }
}

internal fun FocusedContentSettings.withRunningWindow(
    category: FocusedContentCategory,
    endAtMs: Long,
    remainingMs: Long
): FocusedContentSettings = when (category) {
    FocusedContentCategory.YOUTUBE -> copy(
        youtubeEndAtMs = endAtMs,
        youtubeRemainingMs = remainingMs,
        youtubeTimerExhausted = false
    )
    FocusedContentCategory.SOCIAL -> copy(
        socialEndAtMs = endAtMs,
        socialRemainingMs = remainingMs,
        socialTimerExhausted = false
    )
    FocusedContentCategory.BROWSER -> copy(
        browserEndAtMs = endAtMs,
        browserRemainingMs = remainingMs,
        browserTimerExhausted = false
    )
}

internal fun FocusedContentSettings.withExpiredCategory(
    category: FocusedContentCategory
): FocusedContentSettings = when (category) {
    FocusedContentCategory.YOUTUBE -> copy(
        youtubeEndAtMs = 0L,
        youtubeRemainingMs = 0L,
        youtubeTimerExhausted = true
    )
    FocusedContentCategory.SOCIAL -> copy(
        socialEndAtMs = 0L,
        socialRemainingMs = 0L,
        socialTimerExhausted = true
    )
    FocusedContentCategory.BROWSER -> copy(
        browserEndAtMs = 0L,
        browserRemainingMs = 0L,
        browserTimerExhausted = true
    )
}

internal fun FocusedContentSettings.withClearedOffCategory(
    category: FocusedContentCategory
): FocusedContentSettings = when (category) {
    FocusedContentCategory.YOUTUBE -> copy(
        youtubeEndAtMs = 0L,
        youtubeRemainingMs = 0L,
        youtubeTimerExhausted = false
    )
    FocusedContentCategory.SOCIAL -> copy(
        socialEndAtMs = 0L,
        socialRemainingMs = 0L,
        socialTimerExhausted = false
    )
    FocusedContentCategory.BROWSER -> copy(
        browserEndAtMs = 0L,
        browserRemainingMs = 0L,
        browserTimerExhausted = false
    )
}
