package ru.lessonwidget

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

private fun Context.appearance() = Store.appAppearance(this)
fun Context.isDarkUi(): Boolean = appearance().darkMode
fun Context.uiAccent(): Int = AppAppearance.accents[appearance().accentIndex]
fun Context.uiText(): Int = if (isDarkUi()) 0xFFE9EEFF.toInt() else 0xFF192235.toInt()
fun Context.uiMutedText(): Int = if (isDarkUi()) 0xFFB7C3D9.toInt() else 0xFF63718A.toInt()

private fun blendColor(base: Int, tint: Int, amount: Float): Int {
    val inverse = 1f - amount
    return Color.rgb(
        (Color.red(base) * inverse + Color.red(tint) * amount).toInt(),
        (Color.green(base) * inverse + Color.green(tint) * amount).toInt(),
        (Color.blue(base) * inverse + Color.blue(tint) * amount).toInt(),
    )
}

private fun Context.glassShape(radiusDp: Int): GradientDrawable {
    val style = Store.widgetStyle(this)
    val accent = uiAccent()
    val background = if (isDarkUi()) {
        intArrayOf(
            blendColor(0xFF1A2942.toInt(), style.backgroundStart, 0.24f),
            blendColor(0xFF121D31.toInt(), style.backgroundEnd, 0.2f),
        )
    } else {
        intArrayOf(
            blendColor(0xFFFFFFFF.toInt(), style.backgroundStart, 0.035f),
            blendColor(0xFFF4F7FC.toInt(), style.backgroundEnd, 0.035f),
        )
    }
    return GradientDrawable(GradientDrawable.Orientation.TL_BR, background).apply {
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(dp(1), Color.argb(if (isDarkUi()) 102 else 68, Color.red(accent), Color.green(accent), Color.blue(accent)))
    }
}

fun Context.label(text: String, sizeSp: Float = 14f, bold: Boolean = false, topDp: Int = 0): TextView =
    TextView(this).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(uiText())
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(topDp) }
    }

fun Context.screenHeader(title: String, subtitle: String): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(2), dp(2), dp(2), 0)
        addView(TextView(context).apply {
            text = "LESSONLY  /  ТВОЙ УЧЕБНЫЙ ДЕНЬ"
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(uiAccent())
            setTypeface(typeface, Typeface.BOLD)
        })
        addView(label(title, 28f, bold = true, topDp = 7))
        addView(label(subtitle, 14f, topDp = 3).apply { setTextColor(uiMutedText()) })
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) }
    }

fun Context.actionButton(text: String, onClick: () -> Unit): Button =
    Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 14f
        setTextColor(if (isDarkUi()) 0xFFF4F6FF.toInt() else 0xFF23314A.toInt())
        val shape = glassShape(16)
        background = android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(Color.argb(85, Color.red(uiAccent()), Color.green(uiAccent()), Color.blue(uiAccent()))),
            shape,
            null,
        )
        gravity = android.view.Gravity.CENTER
        minHeight = dp(if (Store.appAppearance(context).compact) 40 else 48)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(6)
        }
    }

fun Context.navigationTile(marker: String, title: String, subtitle: String, onClick: () -> Unit): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        background = android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(Color.argb(68, Color.red(uiAccent()), Color.green(uiAccent()), Color.blue(uiAccent()))),
            glassShape(20),
            null,
        )
        minimumHeight = dp(112)
        isClickable = true
        isFocusable = true
        contentDescription = "$title. $subtitle"
        setOnClickListener { onClick() }
        addView(TextView(context).apply {
            text = marker
            textSize = 10f
            letterSpacing = 0.1f
            setTextColor(uiAccent())
            setTypeface(typeface, Typeface.BOLD)
        })
        addView(TextView(context).apply {
            text = title
            textSize = 16f
            setTextColor(uiText())
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(7) }
        })
        addView(TextView(context).apply {
            text = subtitle
            textSize = 12f
            setTextColor(uiMutedText())
            maxLines = 2
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(3) }
        })
        elevation = dp(2).toFloat()
    }

fun Context.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    val compact = Store.appAppearance(context).compact
    setPadding(dp(if (compact) 12 else 16), dp(if (compact) 10 else 14), dp(if (compact) 12 else 16), dp(if (compact) 10 else 14))
    background = glassShape(if (compact) 16 else 22)
    elevation = dp(3).toFloat()
    layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
        topMargin = dp(12)
    }
}

/** Прокручиваемый вертикальный экран с отступами; содержимое добавляется в [build]. */
fun Activity.showScreen(build: (LinearLayout) -> Unit) {
    val dark = Store.appAppearance(this).darkMode
    val widgetStyle = Store.widgetStyle(this)
    window.statusBarColor = if (dark) {
        blendColor(0xFF0B1020.toInt(), widgetStyle.backgroundStart, 0.12f)
    } else {
        0xFFE9EEF8.toInt()
    }
    window.navigationBarColor = window.statusBarColor
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
        val navigationFlag = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        } else 0
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or navigationFlag
    }
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val compact = Store.appAppearance(this@showScreen).compact
        setPadding(dp(if (compact) 12 else 18), dp(if (compact) 14 else 20), dp(if (compact) 12 else 18), dp(24))
        minimumHeight = resources.displayMetrics.heightPixels
        background = if (Store.appAppearance(this@showScreen).darkMode) {
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    blendColor(0xFF0B1020.toInt(), widgetStyle.backgroundStart, 0.16f),
                    blendColor(0xFF111A2D.toInt(), widgetStyle.backgroundEnd, 0.12f),
                    0xFF0A1220.toInt(),
                ),
            )
        } else {
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFFE9EEF8.toInt(), 0xFFF7F9FD.toInt()),
            )
        }
    }
    build(root)
    if (Store.appAppearance(this).animations) {
        root.alpha = 0f
        root.animate().alpha(1f).setDuration(220).start()
    }
    setContentView(
        ScrollView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(root, ViewGroup.LayoutParams(MATCH, WRAP))
        },
    )
}
