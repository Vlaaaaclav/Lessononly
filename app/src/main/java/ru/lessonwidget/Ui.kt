package ru.lessonwidget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

private fun Context.appearance() = Store.appAppearance(this)
fun Context.isDarkUi(): Boolean = appearance().darkMode
private fun Context.dynamicColor(name: String): Int? {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
        appearance().themeMode != ThemeMode.SYSTEM
    ) return null
    val id = resources.getIdentifier(name, "color", "android")
    return id.takeIf { it != 0 }?.let(::getColor)
}

fun Context.uiAccent(): Int = dynamicColor(
    if (isDarkUi()) "system_accent1_200" else "system_accent1_600",
)?.takeIf { appearance().accentIndex != 0 } ?: if (appearance().accentIndex == 0) {
    getColor(if (isDarkUi()) R.color.lessonly_dark_primary else R.color.lessonly_light_primary)
} else {
    AppAppearance.accents[appearance().accentIndex]
}
fun Context.uiText(): Int = dynamicColor(
    if (isDarkUi()) "system_neutral1_50" else "system_neutral1_900",
) ?: getColor(if (isDarkUi()) R.color.lessonly_dark_on_surface else R.color.lessonly_light_on_surface)
fun Context.uiMutedText(): Int = dynamicColor(
    if (isDarkUi()) "system_neutral2_200" else "system_neutral2_700",
) ?: getColor(if (isDarkUi()) R.color.lessonly_dark_on_surface_variant else R.color.lessonly_light_on_surface_variant)
fun Context.uiBackground(): Int = dynamicColor(
    if (isDarkUi()) "system_neutral1_900" else "system_neutral1_10",
) ?: getColor(if (isDarkUi()) R.color.lessonly_dark_background else R.color.lessonly_light_background)
fun Context.uiSurface(): Int = dynamicColor(
    if (isDarkUi()) "system_neutral1_800" else "system_neutral1_50",
) ?: getColor(if (isDarkUi()) R.color.lessonly_dark_surface else R.color.lessonly_light_surface)
fun Context.uiSurfaceHigh(): Int = dynamicColor(
    if (isDarkUi()) "system_neutral1_700" else "system_neutral1_0",
) ?: getColor(if (isDarkUi()) R.color.lessonly_dark_surface_high else R.color.lessonly_light_surface_high)
fun Context.uiOutline(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_outline else R.color.lessonly_light_outline)
fun Context.uiPrimaryContainer(): Int = dynamicColor(
    if (isDarkUi()) "system_accent1_700" else "system_accent1_100",
) ?: getColor(if (isDarkUi()) R.color.lessonly_dark_primary_container else R.color.lessonly_light_primary_container)
fun Context.uiError(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_error else R.color.lessonly_light_error)
fun Context.uiSuccess(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_success else R.color.lessonly_light_success)
fun Context.uiWarning(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_warning else R.color.lessonly_light_warning)

fun addDivider(parent: LinearLayout) {
    parent.addView(View(parent.context).apply {
        setBackgroundColor(parent.context.uiOutline())
        alpha = 0.45f
        layoutParams = LinearLayout.LayoutParams(
            MATCH,
            parent.context.dp(1),
        )
    })
}

fun Context.uiAccentRipple(alpha: Int): ColorStateList =
    ColorStateList.valueOf(Color.argb(alpha, Color.red(uiAccent()), Color.green(uiAccent()), Color.blue(uiAccent())))

private fun Context.glassShape(radiusDp: Int): GradientDrawable {
    return GradientDrawable().apply {
        setColor(uiSurfaceHigh())
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(dp(1), uiOutline())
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
            text = "LESSONLY"
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(uiAccent())
            setTypeface(typeface, Typeface.BOLD)
        })
        addView(label(title, 27f, bold = true, topDp = 5))
        addView(label(subtitle, 13f, topDp = 2).apply { setTextColor(uiMutedText()) })
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(4) }
    }

fun Context.actionButton(text: String, onClick: () -> Unit): Button =
    Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 14f
        setTextColor(uiText())
        val shape = glassShape(16)
        background = android.graphics.drawable.RippleDrawable(
            uiAccentRipple(85),
            shape,
            null,
        )
        gravity = android.view.Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(4)
        }
    }

fun Context.navigationTile(marker: String, title: String, subtitle: String, onClick: () -> Unit): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        background = android.graphics.drawable.RippleDrawable(
            uiAccentRipple(68),
            GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(10).toFloat()
            },
            null,
        )
        isClickable = true
        isFocusable = true
        contentDescription = "$title. $subtitle"
        setOnClickListener { onClick() }
        addView(TextView(context).apply {
            text = marker
            textSize = 18f
            setTextColor(uiAccent())
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(32), WRAP)
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = title
                textSize = 15f
                setTextColor(uiText())
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            addView(TextView(context).apply {
                text = subtitle
                textSize = 12f
                setTextColor(uiMutedText())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(2) }
            })
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                marginStart = dp(8)
            }
        })
        addView(TextView(context).apply {
            text = "›"
            textSize = 20f
            setTextColor(uiMutedText())
        })
    }

fun Context.sectionHeading(
    title: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
        topMargin = dp(16)
        bottomMargin = dp(2)
    }
    addView(label(title, 18f, bold = true), LinearLayout.LayoutParams(0, WRAP, 1f))
    if (actionText != null) {
        addView(TextView(context).apply {
            text = actionText
            textSize = 13f
            setTextColor(uiAccent())
            if (onAction != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onAction() }
            }
        })
    }
}

fun Context.emptyState(glyph: String, title: String, description: String): LinearLayout = card().apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    addView(TextView(context).apply {
        text = glyph
        textSize = 22f
        gravity = Gravity.CENTER
        setTextColor(uiAccent())
        background = GradientDrawable().apply {
            setColor(uiPrimaryContainer())
            cornerRadius = dp(14).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
            marginEnd = dp(12)
        }
    })
    addView(LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(title, 15f, bold = true))
        addView(label(description, 12f, topDp = 4).apply {
            setTextColor(uiMutedText())
        })
        layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
    })
}

fun Context.unavailableTile(marker: String, title: String, description: String): LinearLayout =
    navigationTile(marker, title, description) {}.apply {
        isClickable = false
        isFocusable = false
        isEnabled = false
        alpha = 0.62f
    }

fun Context.inputField(hintText: String, multiline: Boolean = false): EditText = EditText(this).apply {
    hint = hintText
    textSize = 14f
    setTextColor(uiText())
    setHintTextColor(uiMutedText())
    background = glassShape(12)
    minHeight = dp(48)
    setPadding(dp(12), dp(10), dp(12), dp(10))
    if (!multiline) {
        isSingleLine = true
    } else {
        minLines = 2
        gravity = Gravity.TOP or Gravity.START
    }
}

fun Context.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    val compact = Store.appAppearance(context).compact
    setPadding(dp(if (compact) 14 else 16), dp(if (compact) 10 else 12), dp(if (compact) 14 else 16), dp(if (compact) 10 else 12))
    background = glassShape(if (compact) 14 else 16)
    layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
        topMargin = dp(10)
    }
}

enum class MainSection(val title: String, val iconRes: Int) {
    HOME("Главная", R.drawable.ic_nav_home),
    SCHEDULE("Расписание", R.drawable.ic_nav_schedule),
    DIARY("Дневник", R.drawable.ic_nav_diary),
    MORE("Ещё", R.drawable.ic_nav_more),
}

private fun Context.bottomNavigation(
    selected: MainSection,
    onSelected: (MainSection) -> Unit,
): LinearLayout = LinearLayout(this).apply {
    val animationsEnabled = Store.appAppearance(context).animations
    orientation = LinearLayout.HORIZONTAL
    gravity = android.view.Gravity.CENTER
    setPadding(dp(6), dp(4), dp(6), dp(4))
    background = GradientDrawable().apply {
        setColor(uiSurfaceHigh())
        setStroke(dp(1), uiOutline())
        cornerRadius = dp(18).toFloat()
    }
    layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
        setMargins(dp(10), dp(4), dp(10), dp(6))
    }
    MainSection.entries.forEach { section ->
        val active = section == selected
        val icon = android.widget.ImageView(context).apply {
            setImageResource(section.iconRes)
            setColorFilter(if (active) uiAccent() else uiMutedText())
            contentDescription = section.title
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }
        val title = TextView(context).apply {
            text = section.title
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(if (active) uiAccent() else uiMutedText())
            if (active) setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(2) }
        }
        val indicator = View(context).apply {
            background = GradientDrawable().apply {
                setColor(if (active) uiAccent() else Color.TRANSPARENT)
                cornerRadius = dp(2).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(2)).apply {
                topMargin = dp(3)
            }
            if (active && animationsEnabled) scaleX = 0f
        }
        val item = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(6))
            val accent = uiAccent()
            background = RippleDrawable(
                ColorStateList(
                    arrayOf(
                        intArrayOf(android.R.attr.state_hovered),
                        intArrayOf(android.R.attr.state_pressed),
                        intArrayOf(),
                    ),
                    intArrayOf(
                        Color.argb(44, Color.red(accent), Color.green(accent), Color.blue(accent)),
                        Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent)),
                        Color.TRANSPARENT,
                    ),
                ),
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(12).toFloat()
                },
                null,
            )
            isClickable = true
            isFocusable = true
            contentDescription = section.title
            setOnClickListener { onSelected(section) }
            addView(icon)
            addView(title)
            addView(indicator)
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        item.setOnHoverListener { view, event ->
            val hovered = event.action == android.view.MotionEvent.ACTION_HOVER_ENTER ||
                event.action == android.view.MotionEvent.ACTION_HOVER_MOVE
            view.isHovered = hovered
            val color = if (active || hovered) uiAccent() else uiMutedText()
            icon.setColorFilter(color)
            title.setTextColor(color)
            title.setTypeface(title.typeface, if (active || hovered) Typeface.BOLD else Typeface.NORMAL)
            view.alpha = if (hovered) 1f else 0.82f
            false
        }
        item.alpha = if (active) 1f else 0.82f
        if (active && animationsEnabled) {
            item.post {
                icon.scaleX = 0.92f
                icon.scaleY = 0.92f
                icon.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(180)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                title.alpha = 0f
                title.translationY = dp(4).toFloat()
                title.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(160)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                indicator.animate()
                    .scaleX(1f)
                    .setDuration(180)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
        }
        addView(item)
    }
}

/** Прокручиваемый вертикальный экран с отступами; содержимое добавляется в [build]. */
fun Activity.showScreen(
    selectedSection: MainSection = MainSection.MORE,
    onSectionSelected: ((MainSection) -> Unit)? = null,
    build: (LinearLayout) -> Unit,
) {
    val dark = Store.appAppearance(this).darkMode
    window.statusBarColor = uiBackground()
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
        setPadding(dp(if (compact) 14 else 18), dp(if (compact) 14 else 18), dp(if (compact) 14 else 18), dp(88))
        setBackgroundColor(uiBackground())
    }
    build(root)
    val animationsEnabled = Store.appAppearance(this).animations
    val scroll = ScrollView(this).apply {
        setBackgroundColor(Color.TRANSPARENT)
        isFillViewport = true
        addView(root, ViewGroup.LayoutParams(MATCH, WRAP))
    }
    if (animationsEnabled) {
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            child.alpha = 0f
            child.translationY = dp(7).toFloat()
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((index * 18L).coerceAtMost(126L))
                .setDuration(190)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }
    val navigationAction: (MainSection) -> Unit = onSectionSelected ?: { section ->
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SECTION, section.ordinal)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        if (this !is MainActivity) finish()
    }
    val frame = FrameLayout(this).apply {
        setBackgroundColor(uiBackground())
        addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
    }
    val navigation = bottomNavigation(selectedSection, navigationAction)
    fun navigationLayoutParams() = FrameLayout.LayoutParams(
        MATCH,
        WRAP,
        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
    ).apply {
        setMargins(dp(10), dp(4), dp(10), dp(6))
    }

    frame.addView(navigation, navigationLayoutParams())
    ViewCompat.setOnApplyWindowInsetsListener(frame) { _, insets ->
        val safeInsets = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        )
        scroll.setPadding(0, safeInsets.top, 0, 0)
        navigation.updateLayoutParams<FrameLayout.LayoutParams> {
            bottomMargin = dp(6) + safeInsets.bottom
        }
        insets
    }
    setContentView(frame)
    ViewCompat.requestApplyInsets(frame)
}
