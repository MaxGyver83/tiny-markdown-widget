package com.goodtemperapps.tinymarkdownwidget

import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsetsController

/**
 * The system does not infer icon contrast from our background, so declare that the
 * status bar sits on a light surface and must use dark icons.
 */
internal fun Window.useDarkStatusBarIcons() {
    // Needed for API < 35; API 35+ enforces edge-to-edge.
    @Suppress("DEPRECATION")
    statusBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        insetsController?.setSystemBarsAppearance(
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
        )
    } else {
        @Suppress("DEPRECATION")
        decorView.systemUiVisibility =
            decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }
}
