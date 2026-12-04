package ru.lessonwidget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

private fun Bitmap.blur(radius: Int) {
    val width = this.width
    val height = this.height
    val source = IntArray(width * height)
    val horizontal = IntArray(source.size)
    getPixels(source, 0, width, 0, 0, width, height)

    for (y in 0 until height) {
        for (x in 0 until width) {
            var alpha = 0
            var red = 0
            var green = 0
            var blue = 0
            var count = 0
            for (sampleX in (x - radius).coerceAtLeast(0)..(x + radius).coerceAtMost(width - 1)) {
                val color = source[y * width + sampleX]
                alpha += (color ushr 24) and 0xFF
                red += (color ushr 16) and 0xFF
                green += (color ushr 8) and 0xFF
                blue += color and 0xFF
                count++
            }
            horizontal[y * width + x] =
                ((alpha / count) shl 24) or ((red / count) shl 16) or
                ((green / count) shl 8) or (blue / count)
        }
    }

    for (y in 0 until height) {
        for (x in 0 until width) {
            var alpha = 0
            var red = 0
            var green = 0
            var blue = 0
            var count = 0
            for (sampleY in (y - radius).coerceAtLeast(0)..(y + radius).coerceAtMost(height - 1)) {
                val color = horizontal[sampleY * width + x]
                alpha += (color ushr 24) and 0xFF
                red += (color ushr 16) and 0xFF
                green += (color ushr 8) and 0xFF
                blue += color and 0xFF
                count++
            }
            source[y * width + x] =
                ((alpha / count) shl 24) or ((red / count) shl 16) or
                ((green / count) shl 8) or (blue / count)
        }
    }
    setPixels(source, 0, width, 0, 0, width, height)
}

private fun Context.appearance() = Store.appAppearance(this)
fun Context.isDarkUi(): Boolean = appearance().darkMode
fun Context.uiAccent(): Int = if (appearance().accentIndex == 0) {
    getColor(if (isDarkUi()) R.color.lessonly_dark_primary else R.color.lessonly_light_primary)
} else {
    AppAppearance.accents.getOrElse(appearance().accentIndex) {
        getColor(if (isDarkUi()) R.color.lessonly_dark_primary else R.color.lessonly_light_primary)
    }
}
fun Context.uiText(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_on_surface else R.color.lessonly_light_on_surface)
fun Context.uiMutedText(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_on_surface_variant else R.color.lessonly_light_on_surface_variant)
fun Context.uiBackground(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_background else R.color.lessonly_light_background)
fun Context.uiSurface(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_surface else R.color.lessonly_light_surface)
fun Context.uiSurfaceHigh(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_surface_high else R.color.lessonly_light_surface_high)
fun Context.uiOutline(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_outline else R.color.lessonly_light_outline)
fun Context.uiPrimaryContainer(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_primary_container else R.color.lessonly_light_primary_container)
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

fun Context.backButton(onClick: () -> Unit): TextView = TextView(this).apply {
    text = "‹"
    textSize = 30f
    gravity = Gravity.CENTER
    contentDescription = "Назад"
    setTextColor(uiText())
    background = RippleDrawable(
        uiAccentRipple(64),
        GradientDrawable().apply {
            setColor(uiSurfaceHigh())
            cornerRadius = dp(12).toFloat()
        },
        null,
    )
    isClickable = true
    isFocusable = true
    setOnClickListener { onClick() }
    layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
        marginEnd = dp(8)
    }
}

fun Context.screenHeader(
    title: String,
    subtitle: String,
    onBack: (() -> Unit)? = null,
): LinearLayout {
    val titleBlock = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(title, 21f, bold = true))
        addView(label(subtitle, 12f, topDp = 2).apply { setTextColor(uiMutedText()) })
    }
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        if (onBack != null) addView(backButton(onBack))
        addView(
            titleBlock,
            LinearLayout.LayoutParams(if (onBack == null) MATCH else 0, WRAP, if (onBack == null) 0f else 1f),
        )
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(2) }
    }
}

fun Context.actionButton(text: String, onClick: () -> Unit): Button =
    Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 14f
        setTextColor(uiText())
        val shape = glassShape(12)
        background = android.graphics.drawable.RippleDrawable(
            uiAccentRipple(85),
            shape,
            null,
        )
        gravity = android.view.Gravity.CENTER
        minHeight = dp(44)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(4)
        }
    }

fun Context.navigationTile(marker: String, title: String, subtitle: String, onClick: () -> Unit): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(7), dp(8), dp(7))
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
            textSize = 16f
            setTextColor(uiAccent())
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(uiSurfaceHigh())
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = title
                textSize = 14f
                setTextColor(uiText())
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            addView(TextView(context).apply {
                text = subtitle
                textSize = 11f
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
            textSize = 18f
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
        topMargin = dp(12)
        bottomMargin = dp(2)
    }
    addView(label(title, 16f, bold = true), LinearLayout.LayoutParams(0, WRAP, 1f))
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
        textSize = 20f
        gravity = Gravity.CENTER
        setTextColor(uiAccent())
        background = GradientDrawable().apply {
            setColor(uiPrimaryContainer())
            cornerRadius = dp(14).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginEnd = dp(12)
        }
    })
    addView(LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(title, 14f, bold = true))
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
    background = glassShape(10)
    minHeight = dp(44)
    setPadding(dp(12), dp(8), dp(12), dp(8))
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
    setPadding(dp(if (compact) 12 else 14), dp(if (compact) 8 else 10), dp(if (compact) 12 else 14), dp(if (compact) 8 else 10))
    background = GradientDrawable().apply {
        setColor(uiSurface())
        cornerRadius = dp(if (compact) 12 else 14).toFloat()
        setStroke(dp(1), uiOutline())
    }
    layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
        topMargin = dp(8)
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
    backdropSource: ScrollView,
): FrameLayout = FrameLayout(this).apply {
    val animationsEnabled = Store.appAppearance(context).animations
    val navigationStyle = Store.appAppearance(context).navigationStyle
    val dark = isDarkUi()
    setBackgroundColor(Color.TRANSPARENT)
    setPadding(dp(10), dp(4), dp(10), dp(4))
    layoutParams = FrameLayout.LayoutParams(MATCH, dp(62))

    val surface = FrameLayout(context).apply {
        clipToOutline = true
        background = GradientDrawable().apply {
            setColor(if (navigationStyle == NavigationStyle.OPAQUE) uiSurfaceHigh() else uiBackground())
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), uiOutline())
        }
    }
    addView(surface, FrameLayout.LayoutParams(MATCH, MATCH))

    val backdrop = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        if (navigationStyle != NavigationStyle.OPAQUE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(
                dp(18).toFloat(),
                dp(18).toFloat(),
                Shader.TileMode.CLAMP,
            ))
        }
    }
    surface.addView(backdrop, FrameLayout.LayoutParams(MATCH, MATCH))
    if (navigationStyle == NavigationStyle.OPAQUE) backdrop.visibility = View.GONE

    if (navigationStyle == NavigationStyle.BLURRED_TRANSPARENT) {
        surface.addView(View(context).apply {
            background = GradientDrawable().apply {
                setColor(if (dark) Color.argb(88, 17, 19, 24) else Color.argb(96, 247, 249, 253))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), uiOutline())
            }
        }, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    val items = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(3), dp(6), dp(3))
    }
    surface.addView(items, FrameLayout.LayoutParams(MATCH, MATCH))
    MainSection.entries.forEach { section ->
        val active = section == selected
        val icon = android.widget.ImageView(context).apply {
            setImageResource(section.iconRes)
            setColorFilter(if (active) uiAccent() else uiMutedText())
            contentDescription = section.title
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        }
        val title = TextView(context).apply {
            text = section.title
            textSize = 10f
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
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(2)).apply {
                topMargin = dp(2)
            }
            if (active && animationsEnabled) scaleX = 0f
        }
        val item = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(3), dp(3), dp(3), dp(2))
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
        items.addView(item)
    }

    if (navigationStyle != NavigationStyle.OPAQUE) {
        var bitmap: Bitmap? = null
        fun updateBackdrop() {
            val width = surface.width
            val height = surface.height
            if (width <= 0 || height <= 0) return
            val downsample = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 1 else 3
            val bitmapWidth = (width / downsample).coerceAtLeast(1)
            val bitmapHeight = (height / downsample).coerceAtLeast(1)
            val current = bitmap
            val target = if (
                current == null ||
                current.width != bitmapWidth ||
                current.height != bitmapHeight
            ) {
                Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
                    .also { bitmap = it }
            } else {
                current
            }
            target.eraseColor(Color.TRANSPARENT)
            val sourceLocation = IntArray(2)
            val surfaceLocation = IntArray(2)
            backdropSource.getLocationOnScreen(sourceLocation)
            surface.getLocationOnScreen(surfaceLocation)
            val canvas = Canvas(target)
            canvas.save()
            canvas.scale(1f / downsample, 1f / downsample)
            canvas.translate(
                (sourceLocation[0] - surfaceLocation[0]).toFloat(),
                (sourceLocation[1] - surfaceLocation[1]).toFloat(),
            )
            backdropSource.draw(canvas)
            canvas.restore()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) target.blur(5)
            backdrop.setImageBitmap(target)
        }
        val backdropUpdate = Runnable { updateBackdrop() }
        fun scheduleBackdropUpdate(delayMillis: Long = 0L) {
            surface.removeCallbacks(backdropUpdate)
            surface.postDelayed(backdropUpdate, delayMillis)
        }
        surface.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            scheduleBackdropUpdate()
        }
        backdropSource.setOnScrollChangeListener { _, _, _, _, _ ->
            scheduleBackdropUpdate(90L)
        }
        surface.post {
            updateBackdrop()
            surface.postDelayed({ updateBackdrop() }, 240L)
        }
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
        setPadding(dp(if (compact) 12 else 16), dp(if (compact) 12 else 16), dp(if (compact) 12 else 16), dp(68))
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
        root.alpha = 0f
        root.translationY = dp(4).toFloat()
        root.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(150)
            .setInterpolator(DecelerateInterpolator())
            .start()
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
    val navigation = bottomNavigation(selectedSection, navigationAction, scroll)
    fun navigationLayoutParams() = FrameLayout.LayoutParams(
        MATCH,
        dp(62),
        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
    )

    frame.addView(navigation, navigationLayoutParams())
    ViewCompat.setOnApplyWindowInsetsListener(frame) { _, insets ->
        val safeInsets = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        )
        scroll.setPadding(0, safeInsets.top, 0, 0)
        navigation.updateLayoutParams<FrameLayout.LayoutParams> {
            bottomMargin = safeInsets.bottom
        }
        insets
    }
    setContentView(frame)
    ViewCompat.requestApplyInsets(frame)
}
