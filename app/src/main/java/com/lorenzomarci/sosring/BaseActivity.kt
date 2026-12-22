package com.lorenzomarci.sosring

import android.content.res.Configuration
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat

abstract class BaseActivity : AppCompatActivity() {

    protected open val statusBarAttribute: Int = android.R.attr.colorBackground
    protected open val navigationBarAttribute: Int = android.R.attr.colorBackground

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(ThemeManager.themeResId(PrefsManager(this).themePalette))
        super.onCreate(savedInstanceState)
        applySystemBars()
    }

    override fun onResume() {
        super.onResume()
        applySystemBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    @Suppress("DEPRECATION")
    protected fun applySystemBars() {
        val statusBar = ThemeManager.color(this, statusBarAttribute)
        val navigationBar = ThemeManager.color(this, navigationBarAttribute)
        window.statusBarColor = statusBar
        window.navigationBarColor = navigationBar
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = isLight(statusBar)
            isAppearanceLightNavigationBars = isLight(navigationBar)
        }
    }

    private fun isLight(color: Int): Boolean = ColorUtils.calculateLuminance(color) > LIGHT_LUMINANCE

    private companion object {
        const val LIGHT_LUMINANCE = 0.4
    }
}
