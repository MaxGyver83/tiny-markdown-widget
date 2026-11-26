package com.goodtemperapps.tinymarkdownwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration.ORIENTATION_PORTRAIT
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import java.io.BufferedReader
import java.io.InputStreamReader

class MarkdownWidgetProvider : AppWidgetProvider() {

    private data class WidgetSize(
        val widthPx: Int,
        val heightPx: Int,
        val heightDp: Int,
        val portrait: Boolean,
    )

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val updateActions = setOf(
            AppWidgetManager.ACTION_APPWIDGET_UPDATE,
            AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED,
            ACTION_RELOAD,
        )
        if (action in updateActions) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val widgetIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
                ?: intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                    .takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }
                    ?.let { intArrayOf(it) }
                ?: manager.getAppWidgetIds(ComponentName(appContext, MarkdownWidgetProvider::class.java))

            // A resize broadcast carries the new size in the intent. getAppWidgetOptions()
            // can still return the old values while the broadcast is being processed.
            val options = intent.getBundleExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS)

            fun render(useIntentOptions: Boolean) {
                widgetIds.forEach { id ->
                    try {
                        updateWidget(appContext, manager, id, if (useIntentOptions) options else null)
                    } catch (_: Exception) {
                        // Keep the widget usable even if a single update fails.
                    }
                }
            }

            if (action == AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED) {
                val pendingResult = goAsync()
                render(true)
                // Some launchers persist the final size just after sending the broadcast.
                // Render once more with those values to avoid a scaled-down stale bitmap.
                Handler(Looper.getMainLooper()).postDelayed({
                    render(false)
                    pendingResult.finish()
                }, 300L)
            } else {
                // Reloads are ordinary update broadcasts. Doing the work inline makes sure
                // the bitmap reaches the launcher before the broadcast finishes.
                render(true)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPrefs.delete(context, it) }
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        options: Bundle? = null,
    ) {
        val prefs = WidgetPrefs.load(context, widgetId)
        val views = RemoteViews(context.packageName, R.layout.widget)
        val size = widgetSize(context, manager, widgetId, options)

        // App widgets don't expose their size in grid cells. These thresholds cover the
        // common one-row heights: ~40dp (legacy grids), ~102dp portrait / ~51dp landscape
        // on current launchers. Anything taller is treated as at least two rows.
        val singleRow = size.heightDp <= if (size.portrait) ONE_ROW_PORTRAIT_DP else ONE_ROW_LANDSCAPE_DP
        val showFileName = prefs.showFileName && !singleRow

        // Only the root background becomes translucent. The renderer keeps the opaque
        // color so link/code contrast stays correct; the bitmap itself is transparent.
        val alpha = (prefs.backgroundAlpha * 255f / 100f).toInt().coerceIn(0, 255)
        val rootBackground = Color.argb(
            alpha,
            Color.red(prefs.backgroundColor),
            Color.green(prefs.backgroundColor),
            Color.blue(prefs.backgroundColor),
        )
        views.setInt(R.id.widget_root, "setBackgroundColor", rootBackground)
        views.setTextViewText(R.id.file_name, prefs.fileName ?: context.getString(R.string.no_file))
        views.setTextColor(R.id.file_name, prefs.textColor)
        views.setViewVisibility(
            R.id.widget_header,
            if (showFileName) View.VISIBLE else View.GONE,
        )
        if (!showFileName) {
            // No header means no buttons: tapping the document opens the settings.
            views.setOnClickPendingIntent(R.id.markdown_image, settingsPendingIntent(context, widgetId))
        }
        views.setTextColor(R.id.reload_button, prefs.textColor)
        views.setTextColor(R.id.settings_button, prefs.textColor)
        views.setInt(R.id.reload_button, "setBackgroundColor", Color.TRANSPARENT)
        views.setInt(R.id.settings_button, "setBackgroundColor", Color.TRANSPARENT)
        views.setOnClickPendingIntent(R.id.reload_button, reloadPendingIntent(context, widgetId))
        views.setOnClickPendingIntent(R.id.settings_button, settingsPendingIntent(context, widgetId))

        val headerPx = (40 * context.resources.displayMetrics.density).toInt()
        val contentHeightPx = (size.heightPx - if (showFileName) headerPx else 0).coerceAtLeast(48)
        val content = if (prefs.uri == null) {
            context.getString(R.string.hint_no_file)
        } else {
            try {
                readMarkdown(context, prefs.uri)
            } catch (_: Exception) {
                context.getString(R.string.error_read)
            }
        }

        views.setImageViewBitmap(
            R.id.markdown_image,
            MarkdownRenderer.render(
                context = context,
                markdown = content,
                widthPx = size.widthPx,
                heightPx = contentHeightPx,
                fontSizeSp = prefs.fontSizeSp,
                textColor = prefs.textColor,
                backgroundColor = prefs.backgroundColor,
            ),
        )
        manager.updateAppWidget(widgetId, views)
    }

    private fun widgetSize(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        options: Bundle?,
    ): WidgetSize {
        val effectiveOptions = manager.getAppWidgetOptions(widgetId)
        if (options != null) effectiveOptions.putAll(options)
        val portrait = context.resources.configuration.orientation == ORIENTATION_PORTRAIT
        val widthKey = if (portrait) {
            AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
        } else {
            AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
        }
        val heightKey = if (portrait) {
            AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
        } else {
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        }
        val widthDp = effectiveOptions.getInt(widthKey, 180)
        val heightDp = effectiveOptions.getInt(heightKey, 180)
        val density = context.resources.displayMetrics.density
        return WidgetSize(
            widthPx = (widthDp * density).toInt().coerceAtLeast(48),
            heightPx = (heightDp * density).toInt().coerceAtLeast(48),
            heightDp = heightDp,
            portrait = portrait,
        )
    }

    private fun readMarkdown(context: Context, uriString: String): String {
        val uri = Uri.parse(uriString)
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Cannot open $uri")
        val reader: BufferedReader = InputStreamReader(stream, Charsets.UTF_8).buffered()
        return reader.use { readLimited(it, MAX_CHARS) }
    }

    private fun readLimited(reader: BufferedReader, limit: Int): String {
        val result = StringBuilder()
        val buffer = CharArray(4096)
        var total = 0
        while (true) {
            val read = reader.read(buffer)
            if (read < 0) break
            val take = minOf(read, limit - total)
            if (take <= 0) {
                result.append('\n').append('…')
                break
            }
            result.append(buffer, 0, take)
            total += take
        }
        return result.toString()
    }

    private fun reloadPendingIntent(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, MarkdownWidgetProvider::class.java).apply {
            action = ACTION_RELOAD
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
        }
        return PendingIntent.getBroadcast(
            context,
            widgetId * 2,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun settingsPendingIntent(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, WidgetConfigActivity::class.java).apply {
            putExtra(WidgetConfigActivity.EXTRA_WIDGET_ID, widgetId)
        }
        return PendingIntent.getActivity(
            context,
            widgetId * 2 + 1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        // APPWIDGET_UPDATE is a system-only broadcast; use a private action for manual reloads.
        private const val ACTION_RELOAD = "com.goodtemperapps.tinymarkdownwidget.RELOAD"
        private const val MAX_CHARS = 1_000_000
        private const val ONE_ROW_PORTRAIT_DP = 105
        private const val ONE_ROW_LANDSCAPE_DP = 60

        fun refresh(context: Context, widgetId: Int) {
            val intent = Intent(context, MarkdownWidgetProvider::class.java).apply {
                action = ACTION_RELOAD
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
            }
            context.sendBroadcast(intent)
        }
    }
}
