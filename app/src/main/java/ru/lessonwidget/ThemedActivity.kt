package ru.lessonwidget

import android.app.ActivityManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity

abstract class ThemedActivity : ComponentActivity() {
    private var configuredDarkIcon: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (Store.appAppearance(this).darkMode) R.style.AppThemeDark else R.style.AppThemeLight)
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        val darkMode = Store.appAppearance(this).darkMode
        if (configuredDarkIcon != darkMode) {
            updateAppIcon(darkMode)
            configuredDarkIcon = darkMode
        }
    }

    private fun updateAppIcon(darkMode: Boolean) {
        val darkAlias = ComponentName(this, "$packageName.MainActivityDark")
        val lightAlias = ComponentName(this, "$packageName.MainActivityLight")
        setAliasEnabled(darkAlias, darkMode, manifestEnabled = true)
        setAliasEnabled(lightAlias, !darkMode, manifestEnabled = false)

        val iconResource = if (darkMode) R.drawable.lessonly_logo_black else R.drawable.lessonly_logo_white
        val icon = BitmapFactory.decodeResource(
            resources,
            iconResource,
            BitmapFactory.Options().apply { inSampleSize = 4 },
        )
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(getString(R.string.app_name), icon))
    }

    private fun setAliasEnabled(
        alias: ComponentName,
        enabled: Boolean,
        manifestEnabled: Boolean,
    ) {
        val currentState = packageManager.getComponentEnabledSetting(alias)
        val currentlyEnabled = when (currentState) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> manifestEnabled
        }
        if (currentlyEnabled != enabled) {
            packageManager.setComponentEnabledSetting(
                alias,
                if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
