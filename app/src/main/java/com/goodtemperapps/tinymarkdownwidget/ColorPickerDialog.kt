package com.goodtemperapps.tinymarkdownwidget

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Small HSV color picker drawn on Canvas, without any external dependency. */
class ColorPickerDialog(
    context: Context,
    initial: Int,
    private val onPick: (Int) -> Unit,
) : Dialog(context) {

    private val hsv = FloatArray(3)
    private var updating = false
    private lateinit var square: SvView
    private lateinit var slider: HueView
    private lateinit var preview: View
    private lateinit var hex: EditText

    init {
        Color.colorToHSV(initial, hsv)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.color_picker_title)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
        }
        square = SvView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(240f), dp(240f))
        }
        slider = HueView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(240f), dp(24f)).apply {
                topMargin = dp(16f)
            }
        }
        preview = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40f),
            ).apply { topMargin = dp(16f) }
        }
        hex = EditText(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12f) }
            gravity = Gravity.CENTER_HORIZONTAL
            maxLines = 1
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (updating) return
                    val parsed = WidgetPrefs.parseColor(s?.toString().orEmpty()) ?: return
                    Color.colorToHSV(parsed, hsv)
                    update()
                }
            })
        }
        val ok = Button(context).apply {
            text = context.getString(android.R.string.ok)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.END
                topMargin = dp(12f)
            }
            setOnClickListener {
                val parsed = WidgetPrefs.parseColor(hex.text.toString())
                if (parsed == null) {
                    hex.error = context.getString(R.string.toast_invalid_color)
                } else {
                    onPick(parsed)
                    dismiss()
                }
            }
        }

        root.addView(square)
        root.addView(slider)
        root.addView(preview)
        root.addView(hex)
        root.addView(ok)
        setContentView(root)
        update()
    }

    override fun onStart() {
        super.onStart()
        // The decor view exists only after the dialog window is attached.
        window?.useDarkStatusBarIcons()
    }

    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        context.resources.displayMetrics,
    ).toInt()

    private fun color(): Int = Color.HSVToColor(hsv)

    private fun hexColor(color: Int): String =
        String.format(Locale.US, "#%06X", 0xFFFFFF and color)

    private fun update() {
        updating = true
        try {
            val color = color()
            preview.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(color)
                setStroke(dp(1f), Color.GRAY)
            }
            val text = hexColor(color)
            if (hex.text.toString() != text) hex.setText(text)
            square.invalidate()
            slider.invalidate()
        } finally {
            updating = false
        }
    }

    private fun clamp(value: Float): Float = max(0f, min(1f, value))

    private inner class SvView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val white = Paint(Paint.ANTI_ALIAS_FLAG)
        private val black = Paint(Paint.ANTI_ALIAS_FLAG)
        private val markerOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        private val markerInner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            paint.color = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
            canvas.drawRect(0f, 0f, w, h, paint)
            // Saturation grows left to right: white on the left, pure hue on the right.
            white.shader = LinearGradient(
                0f, 0f, w, 0f, Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, white)
            black.shader = LinearGradient(
                0f, 0f, 0f, h, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, black)
            val x = hsv[1] * w
            val y = (1f - hsv[2]) * h
            canvas.drawCircle(x, y, dp(9f).toFloat(), markerOuter)
            canvas.drawCircle(x, y, dp(6f).toFloat(), markerInner)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                hsv[1] = clamp(event.x / width)
                hsv[2] = clamp(1f - event.y / height)
                update()
                return true
            }
            return super.onTouchEvent(event)
        }
    }

    private inner class HueView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = dp(3f).toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            paint.shader = LinearGradient(
                0f, 0f, w, 0f,
                intArrayOf(
                    Color.RED, Color.YELLOW, Color.GREEN,
                    Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED,
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            val x = hsv[0] / 360f * w
            canvas.drawLine(x, 0f, x, h, marker)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                hsv[0] = clamp(event.x / width) * 360f
                update()
                return true
            }
            return super.onTouchEvent(event)
        }
    }
}
