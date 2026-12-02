package ru.lessonwidget

import android.app.Activity
import android.os.Bundle

abstract class ThemedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (Store.appAppearance(this).darkMode) R.style.AppThemeDark else R.style.AppThemeLight)
        super.onCreate(savedInstanceState)
    }
}
