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
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.io.BufferedReader
import java.io.InputStreamReader

class MarkdownWidgetProvider : AppWidgetProvider() {

    private data class WidgetSize(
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
            views.setOnClickPendingIntent(R.id.markdown_text, settingsPendingIntent(context, widgetId))
            views.setOnClickPendingIntent(R.id.markdown_blocks, settingsPendingIntent(context, widgetId))
        }
        views.setTextColor(R.id.reload_button, prefs.textColor)
        views.setTextColor(R.id.settings_button, prefs.textColor)
        views.setInt(R.id.reload_button, "setBackgroundColor", Color.TRANSPARENT)
        views.setInt(R.id.settings_button, "setBackgroundColor", Color.TRANSPARENT)
        views.setOnClickPendingIntent(R.id.reload_button, reloadPendingIntent(context, widgetId))
        views.setOnClickPendingIntent(R.id.settings_button, settingsPendingIntent(context, widgetId))

        val content = if (prefs.uri == null) {
            context.getString(R.string.hint_no_file)
        } else {
            try {
                readMarkdown(context, prefs.uri)
            } catch (_: Exception) {
                context.getString(R.string.error_read)
            }
        }

        // The launcher lays the text out at the widget's real width, so paragraphs and lists
        // wrap in the right place instead of inside a guessed bitmap size. RemoteViews travels
        // through Binder, so keep the spanned text well below the ~1 MB transaction limit; a
        // widget only ever shows its first screenful anyway.
        val markdown = if (content.length <= MAX_TEXT_CHARS) {
            content
        } else {
            content.substring(0, MAX_TEXT_CHARS) + "\n…"
        }
        // Pixels instead of SP: some launchers do not apply the system display-size override to
        // RemoteViews, which would make the text (and the span metrics computed here) disagree.
        // Deriving both from this context's metrics keeps size, padding and indents consistent.
        val metrics = context.resources.displayMetrics
        val textSizePx = prefs.fontSizeSp * metrics.density * context.resources.configuration.fontScale
        val padding = (8 * metrics.density).toInt()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Quotes become nested views whose bars span all wrapped lines (RemoteViews.addView).
            views.setViewVisibility(R.id.markdown_text, View.GONE)
            views.setViewVisibility(R.id.markdown_blocks, View.VISIBLE)
            views.setViewPadding(R.id.markdown_blocks, padding, padding, padding, padding)
            views.removeAllViews(R.id.markdown_blocks)
            val blocks = MarkdownRenderer.buildBlocks(
                context = context,
                markdown = markdown,
                fontSizeSp = prefs.fontSizeSp,
                textColor = prefs.textColor,
                backgroundColor = prefs.backgroundColor,
            )
            val style = BlockStyle(
                textSizePx = textSizePx,
                textColor = prefs.textColor,
                barColor = MarkdownRenderer.mutedColor(prefs.textColor, prefs.backgroundColor),
                barWidthPx = (2 * metrics.density).toInt().coerceAtLeast(1),
                quoteGapPx = (8 * metrics.density).toInt(),
                codePaddingPx = (8 * metrics.density).toInt(),
            )
            addBlocks(context, views, R.id.markdown_blocks, blocks, style)
        } else {
            views.setTextViewText(
                R.id.markdown_text,
                MarkdownRenderer.buildSpanned(
                    context = context,
                    markdown = markdown,
                    fontSizeSp = prefs.fontSizeSp,
                    textColor = prefs.textColor,
                    backgroundColor = prefs.backgroundColor,
                ),
            )
            views.setTextViewTextSize(R.id.markdown_text, TypedValue.COMPLEX_UNIT_PX, textSizePx)
            views.setViewPadding(R.id.markdown_text, padding, padding, padding, padding)
            views.setTextColor(R.id.markdown_text, prefs.textColor)
        }
        manager.updateAppWidget(widgetId, views)
    }

    private data class BlockStyle(
        val textSizePx: Float,
        val textColor: Int,
        val barColor: Int,
        val barWidthPx: Int,
        val quoteGapPx: Int,
        val codePaddingPx: Int,
    )

    /**
     * Adds one view per block. Blank lines between blocks are spacer views with the same text
     * size, so their height matches a real blank line in the text.
     */
    private fun addBlocks(
        context: Context,
        parent: RemoteViews,
        parentId: Int,
        blocks: List<MarkdownBlock>,
        style: BlockStyle,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        blocks.forEachIndexed { index, block ->
            if (index > 0) parent.addView(parentId, textBlock(context, style, " "))
            when (block) {
                is MarkdownBlock.Text -> parent.addView(parentId, textBlock(context, style, block.text))
                is MarkdownBlock.Quote -> {
                    val quote = RemoteViews(context.packageName, R.layout.widget_quote)
                    quote.setInt(R.id.quote_bar, "setBackgroundColor", style.barColor)
                    quote.setViewLayoutWidth(
                        R.id.quote_bar,
                        style.barWidthPx.toFloat(),
                        TypedValue.COMPLEX_UNIT_PX,
                    )
                    quote.setViewPadding(R.id.quote_content, style.quoteGapPx, 0, 0, 0)
                    addBlocks(context, quote, R.id.quote_content, block.blocks, style)
                    parent.addView(parentId, quote)
                }
                is MarkdownBlock.Code -> {
                    val code = RemoteViews(context.packageName, R.layout.widget_code_block)
                    code.setInt(R.id.code_root, "setBackgroundColor", block.backgroundColor)
                    code.setViewPadding(
                        R.id.code_root,
                        style.codePaddingPx,
                        style.codePaddingPx,
                        style.codePaddingPx,
                        style.codePaddingPx,
                    )
                    code.setTextViewText(R.id.code_text, block.text)
                    code.setTextViewTextSize(R.id.code_text, TypedValue.COMPLEX_UNIT_PX, style.textSizePx)
                    code.setTextColor(R.id.code_text, style.textColor)
                    parent.addView(parentId, code)
                }
            }
        }
    }

    private fun textBlock(context: Context, style: BlockStyle, text: CharSequence): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_text_block).apply {
            setTextViewText(R.id.block_text, text)
            setTextViewTextSize(R.id.block_text, TypedValue.COMPLEX_UNIT_PX, style.textSizePx)
            setTextColor(R.id.block_text, style.textColor)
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
        val heightKey = if (portrait) {
            AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
        } else {
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        }
        // Only the height is still needed: it decides whether the header fits. Launchers that
        // report no options get the documented 3x2 default so the header stays visible.
        val heightDp = effectiveOptions.getInt(heightKey, DEFAULT_HEIGHT_DP)
        return WidgetSize(heightDp = heightDp, portrait = portrait)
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

        // Spanned text is sent through Binder, unlike a bitmap. Even with many spans, 50k
        // characters stay below the ~1 MB transaction limit. A widget only shows a screenful.
        private const val MAX_TEXT_CHARS = 50_000
        private const val DEFAULT_HEIGHT_DP = 180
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
