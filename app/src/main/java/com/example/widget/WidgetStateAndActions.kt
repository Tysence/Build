package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import java.util.concurrent.TimeUnit

object BuildWidgetStateKeys {
    val KEY_REVISION = intPreferencesKey("build_widget_revision")
    val PARAM_WIDGET_TYPE = ActionParameters.Key<String>("widget_type")
}

object WidgetIntentHelper {
    const val EXTRA_WIDGET_DESTINATION = "extra_widget_destination"
    const val DEST_TODAY = "today"
    const val DEST_FOCUS_TIMER = "focus_timer"
    const val DEST_STATS = "stats"

    fun createOpenAppIntent(context: Context, destination: String): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WIDGET_DESTINATION, destination)
        }
    }

    /**
     * Zero-bitmap error fallback RemoteViews used by GlanceAppWidget.onCompositionError.
     */
    fun applyZeroBitmapErrorFallback(context: Context, appWidgetId: Int) {
        runCatching {
            val fallback = RemoteViews(context.packageName, R.layout.widget_error_fallback)
            AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
        }
    }
}

/**
 * Pushes DataStore revision mutations AND immediately calls widget.update(context, glanceId)
 * per the glance-appwidget-updates-and-memory skill so Glance never stays stale during active sessions.
 */
object BuildWidgetUpdater {
    private const val PERIODIC_SYNC_WORK_NAME = "build_widgets_periodic_sync"

    suspend fun refreshAllWidgets(context: Context) {
        val appCtx = context.applicationContext
        refreshWidgetClass(appCtx, DailyProgressGlanceWidget())
        refreshWidgetClass(appCtx, FocusTimeGlanceWidget())
        refreshWidgetClass(appCtx, DailyActivityGlanceWidget())
    }

    suspend fun refreshWidget(context: Context, type: BuildWidgetType) {
        val appCtx = context.applicationContext
        when (type) {
            BuildWidgetType.DAILY_PROGRESS -> refreshWidgetClass(appCtx, DailyProgressGlanceWidget())
            BuildWidgetType.FOCUS_TIME -> refreshWidgetClass(appCtx, FocusTimeGlanceWidget())
            BuildWidgetType.DAILY_ACTIVITY -> refreshWidgetClass(appCtx, DailyActivityGlanceWidget())
        }
    }

    private suspend fun <T : GlanceAppWidget> refreshWidgetClass(context: Context, widget: T) {
        runCatching {
            val manager = GlanceAppWidgetManager(context)
            val glanceIds = manager.getGlanceIds(widget::class.java)
            for (glanceId in glanceIds) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    val nextRev = (prefs[BuildWidgetStateKeys.KEY_REVISION] ?: 0) + 1
                    prefs[BuildWidgetStateKeys.KEY_REVISION] = nextRev
                }
                widget.update(context, glanceId)
            }
        }
    }

    /**
     * Schedules a lightweight offline periodic WorkManager refresh using ExistingPeriodicWorkPolicy.KEEP
     * (never starts foreground services or unconditional one-time work from receivers).
     */
    fun schedulePeriodicSync(context: Context) {
        runCatching {
            val request = PeriodicWorkRequestBuilder<BuildWidgetSyncWorker>(
                30L,
                TimeUnit.MINUTES
            ).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_SYNC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}

/**
 * Zero-argument Glance ActionCallback kept intact under R8 via proguard-rules.pro.
 */
class RefreshBuildWidgetsAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val rawType = parameters[BuildWidgetStateKeys.PARAM_WIDGET_TYPE]
        val parsed = rawType?.let { runCatching { BuildWidgetType.valueOf(it) }.getOrNull() }
        if (parsed != null) {
            BuildWidgetUpdater.refreshWidget(context, parsed)
        } else {
            BuildWidgetUpdater.refreshAllWidgets(context)
        }
    }
}

/**
 * Offline background CoroutineWorker keeping home-screen widgets fresh on a 30-minute cadence.
 */
class BuildWidgetSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return runCatching {
            BuildWidgetUpdater.refreshAllWidgets(applicationContext)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
