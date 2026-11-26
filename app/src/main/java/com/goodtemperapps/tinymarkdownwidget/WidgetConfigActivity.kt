package com.goodtemperapps.tinymarkdownwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class WidgetConfigActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var prefs: WidgetPrefs

    private lateinit var fileNameView: TextView
    private lateinit var showFileName: CheckBox
    private lateinit var fontSizeValue: TextView
    private lateinit var fontSizeSeek: SeekBar
    private lateinit var backgroundAlphaValue: TextView
    private lateinit var backgroundAlphaSeek: SeekBar
    private lateinit var backgroundInput: EditText
    private lateinit var textColorInput: EditText
    private lateinit var backgroundPick: Button
    private lateinit var textColorPick: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config)
        window.useDarkStatusBarIcons()
        applySystemBarsInsets()
        setResult(Activity.RESULT_CANCELED)

        widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
        )
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        prefs = WidgetPrefs.load(this, widgetId)
        fileNameView = findViewById(R.id.selected_file_name)
        showFileName = findViewById(R.id.show_file_name)
        fontSizeValue = findViewById(R.id.font_size_value)
        fontSizeSeek = findViewById(R.id.font_size_seek)
        backgroundAlphaValue = findViewById(R.id.background_alpha_value)
        backgroundAlphaSeek = findViewById(R.id.background_alpha_seek)
        backgroundInput = findViewById(R.id.background_color)
        textColorInput = findViewById(R.id.text_color)
        backgroundPick = findViewById(R.id.background_color_pick)
        textColorPick = findViewById(R.id.text_color_pick)

        fileNameView.text = prefs.fileName ?: getString(R.string.no_file)
        showFileName.isChecked = prefs.showFileName
        bindColorField(backgroundInput, backgroundPick, prefs.backgroundColor)
        bindColorField(textColorInput, textColorPick, prefs.textColor)
        fontSizeSeek.progress = (prefs.fontSizeSp - MIN_FONT_SIZE_SP).toInt().coerceIn(0, MAX_PROGRESS)
        updateFontSizeLabel()
        backgroundAlphaSeek.progress = prefs.backgroundAlpha
        updateBackgroundAlphaLabel()

        fontSizeSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateFontSizeLabel()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        backgroundAlphaSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateBackgroundAlphaLabel()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        findViewById<Button>(R.id.select_file_button).setOnClickListener { openFilePicker() }
        findViewById<Button>(R.id.save_button).setOnClickListener { saveAndRefresh() }
    }

    private fun openFilePicker() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("text/markdown", "text/plain", "text/x-markdown", "application/octet-stream"),
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(picker, REQUEST_OPEN_DOCUMENT)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_OPEN_DOCUMENT || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return

        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.error_no_permission, Toast.LENGTH_LONG).show()
        }

        val name = displayName(uri)
        prefs = prefs.copy(uri = uri.toString(), fileName = name)
        WidgetPrefs.save(this, widgetId, prefs)
        fileNameView.text = name ?: getString(R.string.no_file)
    }

    private fun displayName(uri: Uri): String? {
        val cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return it.getString(index)
            }
        }
        return uri.lastPathSegment
    }

    private fun saveAndRefresh() {
        val background = WidgetPrefs.parseColor(backgroundInput.text.toString())
        val textColor = WidgetPrefs.parseColor(textColorInput.text.toString())
        if (background == null || textColor == null) {
            Toast.makeText(this, R.string.toast_invalid_color, Toast.LENGTH_SHORT).show()
            return
        }

        prefs = prefs.copy(
            fontSizeSp = currentFontSize(),
            backgroundColor = background,
            backgroundAlpha = backgroundAlphaSeek.progress,
            textColor = textColor,
            showFileName = showFileName.isChecked,
        )
        WidgetPrefs.save(this, widgetId, prefs)

        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(Activity.RESULT_OK, result)
        MarkdownWidgetProvider.refresh(this, widgetId)
        finish()
    }

    private fun currentFontSize(): Float = MIN_FONT_SIZE_SP + fontSizeSeek.progress

    private fun updateFontSizeLabel() {
        fontSizeValue.text = getString(R.string.font_size_value, currentFontSize().toInt())
    }

    private fun updateBackgroundAlphaLabel() {
        backgroundAlphaValue.text =
            getString(R.string.background_alpha_value, backgroundAlphaSeek.progress)
    }

    /**
     * targetSdk 36 enforces edge-to-edge, so the layout would otherwise start under the
     * status bar. Keep the insets as padding instead of opting out (no longer supported).
     */
    private fun applySystemBarsInsets() {
        val root = findViewById<View>(R.id.config_root)
        val baseTop = root.paddingTop
        val baseBottom = root.paddingBottom
        root.setOnApplyWindowInsetsListener { view, windowInsets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = windowInsets.getInsets(WindowInsets.Type.systemBars())
                top = bars.top
                bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                top = windowInsets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = windowInsets.systemWindowInsetBottom
            }
            view.setPadding(
                view.paddingLeft,
                baseTop + top,
                view.paddingRight,
                baseBottom + bottom,
            )
            windowInsets
        }
    }

    private fun bindColorField(input: EditText, swatch: Button, initial: Int) {
        fun applySwatch(color: Int) {
            swatch.setBackgroundColor(color)
            val brightness =
                (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000
            swatch.setTextColor(if (brightness < 128) Color.WHITE else Color.BLACK)
        }

        applySwatch(initial)
        input.setText(hexColor(initial))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val color = WidgetPrefs.parseColor(s?.toString().orEmpty()) ?: return
                applySwatch(color)
            }
        })
        swatch.text = getString(R.string.config_pick_color)
        swatch.setOnClickListener {
            val current = WidgetPrefs.parseColor(input.text.toString()) ?: initial
            ColorPickerDialog(this, current) { input.setText(hexColor(it)) }.show()
        }
    }

    private fun hexColor(color: Int): String = String.format(Locale.US, "#%06X", 0xFFFFFF and color)

    companion object {
        const val EXTRA_WIDGET_ID = "com.goodtemperapps.tinymarkdownwidget.WIDGET_ID"
        private const val REQUEST_OPEN_DOCUMENT = 42
        private const val MIN_FONT_SIZE_SP = 8f
        private const val MAX_PROGRESS = 24
    }
}
