package com.goodtemperapps.tinymarkdownwidget

import android.content.Context
import android.graphics.Color

data class WidgetPrefs(
    val uri: String?,
    val fileName: String?,
    val fontSizeSp: Float,
    val backgroundColor: Int,
    val backgroundAlpha: Int,
    val textColor: Int,
    val showFileName: Boolean,
) {
    companion object {
        private const val PREFS_NAME = "widget_prefs"
        private const val SUFFIX_URI = "_uri"
        private const val SUFFIX_FILE_NAME = "_file_name"
        private const val SUFFIX_FONT_SIZE = "_font_size"
        private const val SUFFIX_BACKGROUND = "_background"
        private const val SUFFIX_BACKGROUND_ALPHA = "_background_alpha"
        private const val SUFFIX_TEXT_COLOR = "_text_color"
        private const val SUFFIX_SHOW_FILE_NAME = "_show_file_name"

        const val DEFAULT_FONT_SIZE_SP = 14f
        const val DEFAULT_BACKGROUND_ALPHA = 100

        // Match the sticky-note palette in ic_launcher.xml.
        val DEFAULT_BACKGROUND = Color.parseColor("#FFF176")
        val DEFAULT_TEXT_COLOR = Color.parseColor("#795548")

        fun load(context: Context, widgetId: Int): WidgetPrefs {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return WidgetPrefs(
                uri = prefs.getString(widgetId.toString() + SUFFIX_URI, null),
                fileName = prefs.getString(widgetId.toString() + SUFFIX_FILE_NAME, null),
                fontSizeSp = prefs.getFloat(
                    widgetId.toString() + SUFFIX_FONT_SIZE,
                    DEFAULT_FONT_SIZE_SP,
                ),
                backgroundColor = prefs.getInt(
                    widgetId.toString() + SUFFIX_BACKGROUND,
                    DEFAULT_BACKGROUND,
                ),
                backgroundAlpha = prefs.getInt(
                    widgetId.toString() + SUFFIX_BACKGROUND_ALPHA,
                    DEFAULT_BACKGROUND_ALPHA,
                ).coerceIn(0, 100),
                textColor = prefs.getInt(
                    widgetId.toString() + SUFFIX_TEXT_COLOR,
                    DEFAULT_TEXT_COLOR,
                ),
                showFileName = prefs.getBoolean(
                    widgetId.toString() + SUFFIX_SHOW_FILE_NAME,
                    true,
                ),
            )
        }

        fun save(context: Context, widgetId: Int, prefs: WidgetPrefs) {
            val shared = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val key = widgetId.toString()
            shared.edit()
                .putString(key + SUFFIX_URI, prefs.uri)
                .putString(key + SUFFIX_FILE_NAME, prefs.fileName)
                .putFloat(key + SUFFIX_FONT_SIZE, prefs.fontSizeSp)
                .putInt(key + SUFFIX_BACKGROUND, prefs.backgroundColor)
                .putInt(key + SUFFIX_BACKGROUND_ALPHA, prefs.backgroundAlpha)
                .putInt(key + SUFFIX_TEXT_COLOR, prefs.textColor)
                .putBoolean(key + SUFFIX_SHOW_FILE_NAME, prefs.showFileName)
                .apply()
        }

        fun delete(context: Context, widgetId: Int) {
            val shared = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val key = widgetId.toString()
            shared.edit()
                .remove(key + SUFFIX_URI)
                .remove(key + SUFFIX_FILE_NAME)
                .remove(key + SUFFIX_FONT_SIZE)
                .remove(key + SUFFIX_BACKGROUND)
                .remove(key + SUFFIX_BACKGROUND_ALPHA)
                .remove(key + SUFFIX_TEXT_COLOR)
                .remove(key + SUFFIX_SHOW_FILE_NAME)
                .apply()
        }

        fun parseColor(input: String): Int? = try {
            val value = input.trim()
            Color.parseColor(if (value.startsWith("#")) value else "#$value")
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
