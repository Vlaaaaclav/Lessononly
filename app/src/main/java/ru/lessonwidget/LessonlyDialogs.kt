package ru.lessonwidget

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.DatePicker
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.TimePicker
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.time.LocalDate
import java.time.LocalTime

object LessonlyDialogs {
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun message(
        context: Context,
        title: String?,
        message: String,
        positiveText: String = "Понятно",
    ) {
        val parts = create(context, title, bottomSheet = false)
        parts.content.addView(context.label(message, 14f))
        addActions(parts, positiveText, null) { true }
        parts.dialog.show()
        sizeWindow(parts.dialog, context, bottomSheet = false)
        animateIn(parts)
    }

    fun confirm(
        context: Context,
        title: String?,
        message: String,
        positiveText: String,
        negativeText: String = "Отмена",
        onConfirm: () -> Unit,
    ) {
        val parts = create(context, title, bottomSheet = false)
        parts.content.addView(context.label(message, 14f))
        addActions(parts, positiveText, negativeText) {
            onConfirm()
            true
        }
        parts.dialog.show()
        sizeWindow(parts.dialog, context, bottomSheet = false)
        animateIn(parts)
    }

    fun selection(
        context: Context,
        title: String,
        items: List<String>,
        selectedIndex: Int? = null,
        onCancelled: (() -> Unit)? = null,
        onSelected: (Int) -> Unit,
    ) {
        require(items.isNotEmpty()) { "A selection sheet requires at least one option." }
        val parts = create(context, title, bottomSheet = true)
        if (onCancelled != null) parts.dialog.setOnCancelListener { onCancelled() }
        val scroll = ScrollView(context).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(14), context.dp(14), context.dp(14), context.dp(14))
                background = RippleDrawable(
                    context.uiAccentRipple(65),
                    roundedBackground(
                        context,
                        if (selected) context.uiPrimaryContainer() else context.uiSurface(),
                        context.dp(12),
                        if (selected) context.uiAccent() else context.uiOutline(),
                    ),
                    null,
                )
                isClickable = true
                isFocusable = true
            }
            row.addView(context.label(item, 14f, bold = selected), LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(TextView(context).apply {
                text = if (selected) "✓" else "›"
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(if (selected) context.uiAccent() else context.uiMutedText())
                layoutParams = LinearLayout.LayoutParams(context.dp(28), WRAP)
            })
            row.setOnClickListener {
                parts.dialog.dismiss()
                onSelected(index)
            }
            rows.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = context.dp(8)
            })
        }
        scroll.addView(rows)
        parts.content.addView(scroll, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            val maxHeight = minOf(context.dp(520), (context.resources.displayMetrics.heightPixels * 0.58f).toInt())
            height = minOf(context.dp(72 * items.size).coerceAtLeast(context.dp(72)), maxHeight)
        })
        addActions(parts, "Отмена", null) { true }
        parts.dialog.show()
        sizeWindow(parts.dialog, context, bottomSheet = true)
        animateIn(parts)
    }

    fun selectionField(
        context: Context,
        title: String,
        items: List<String>,
        initialIndex: Int,
        onSelected: (Int) -> Unit,
    ): LessonlySelectionField = LessonlySelectionField(context, title, items, initialIndex, onSelected)

    fun input(
        context: Context,
        title: String,
        hint: String,
        initialValue: String = "",
        positiveText: String = "Сохранить",
        multiline: Boolean = false,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        onSubmit: (String) -> String?,
    ) {
        val parts = create(context, title, bottomSheet = false)
        val field = context.inputField(hint, multiline).apply {
            setText(initialValue)
            this.inputType = inputType
        }
        val error = context.label("", 12f, topDp = 6).apply {
            setTextColor(context.uiError())
            visibility = View.GONE
        }
        parts.content.addView(field)
        parts.content.addView(error)
        addActions(parts, positiveText, "Отмена") {
            val validationMessage = onSubmit(field.text.toString())
            if (validationMessage != null) {
                error.text = validationMessage
                error.visibility = View.VISIBLE
                false
            } else {
                true
            }
        }

        parts.dialog.show()
        sizeWindow(parts.dialog, context, bottomSheet = false)
        parts.dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE,
        )
        animateIn(parts)
        field.requestFocus()
    }

    fun datePicker(
        context: Context,
        title: String,
        initialDate: LocalDate,
        onSelected: (LocalDate) -> Unit,
    ) {
        val parts = create(context, title, bottomSheet = true)
        val picker = DatePicker(context).apply {
            init(initialDate.year, initialDate.monthValue - 1, initialDate.dayOfMonth, null)
            calendarViewShown = true
        }
        parts.content.addView(picker, LinearLayout.LayoutParams(MATCH, WRAP))
        addActions(parts, "Выбрать", "Отмена") {
            val result = LocalDate.of(picker.year, picker.month + 1, picker.dayOfMonth)
            onSelected(result)
            true
        }
        parts.dialog.show()
        sizeWindow(parts.dialog, context, bottomSheet = true)
        animateIn(parts)
    }

    fun timePicker(
        context: Context,
        title: String,
        initialTime: LocalTime,
        onSelected: (LocalTime) -> Unit,
    ) {
        val parts = create(context, title, bottomSheet = true)
        val picker = TimePicker(context).apply {
            setIs24HourView(true)
            hour = initialTime.hour
            minute = initialTime.minute
        }
        parts.content.addView(picker, LinearLayout.LayoutParams(MATCH, WRAP))
        addActions(parts, "Выбрать", "Отмена") {
            val result = LocalTime.of(picker.hour, picker.minute)
            onSelected(result)
            true
        }
        parts.dialog.show()
        sizeWindow(parts.dialog, context, bottomSheet = true)
        animateIn(parts)
    }

    private data class DialogParts(
        val dialog: Dialog,
        val panel: LinearLayout,
        val content: LinearLayout,
        val bottomSheet: Boolean,
    )

    private fun create(context: Context, title: String?, bottomSheet: Boolean): DialogParts {
        val dialog = Dialog(context)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(20), context.dp(12), context.dp(20), context.dp(12))
            background = roundedBackground(context, context.uiSurfaceHigh(), context.dp(22), context.uiOutline())
            addView(View(context).apply {
                background = roundedBackground(context, context.uiOutline(), context.dp(2), Color.TRANSPARENT)
                visibility = if (bottomSheet) View.VISIBLE else View.GONE
                layoutParams = LinearLayout.LayoutParams(context.dp(34), context.dp(4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = context.dp(12)
                }
            })
            if (!title.isNullOrBlank()) {
                addView(TextView(context).apply {
                    text = title
                    textSize = 18f
                    setTextColor(context.uiText())
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        bottomMargin = context.dp(12)
                    }
                })
            }
            addView(content, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        ViewCompat.setOnApplyWindowInsetsListener(panel) { view, insets ->
            val bottomInset = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime(),
            ).bottom
            view.setPadding(
                context.dp(20),
                context.dp(12),
                context.dp(20),
                context.dp(12) + bottomInset,
            )
            insets
        }
        val frame = FrameLayout(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(panel, FrameLayout.LayoutParams(MATCH, WRAP).apply {
                gravity = if (bottomSheet) Gravity.BOTTOM else Gravity.CENTER
                leftMargin = if (bottomSheet) 0 else context.dp(16)
                rightMargin = if (bottomSheet) 0 else context.dp(16)
                bottomMargin = if (bottomSheet) context.dp(4) else 0
            })
        }
        dialog.setContentView(frame)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.58f)
            setWindowAnimations(
                if (bottomSheet) R.style.LessonlyBottomSheetAnimation
                else R.style.LessonlyDialogAnimation,
            )
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        return DialogParts(dialog, panel, content, bottomSheet)
    }

    private fun addActions(
        parts: DialogParts,
        positiveText: String,
        negativeText: String?,
        onPositive: () -> Boolean,
    ) {
        val context = parts.panel.context
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = context.dp(14)
            }
        }
        if (negativeText != null) {
            actions.addView(action(context, negativeText, primary = false) {
                parts.dialog.dismiss()
            }, LinearLayout.LayoutParams(0, context.dp(46), 1f).apply {
                marginEnd = context.dp(8)
            })
        }
        actions.addView(action(context, positiveText, primary = true) {
            if (onPositive()) parts.dialog.dismiss()
        },
            LinearLayout.LayoutParams(0, context.dp(46), 1f))
        parts.content.addView(actions)
    }

    private fun action(
        context: Context,
        text: String,
        primary: Boolean,
        onClick: () -> Unit,
    ): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(if (primary) context.uiAccent() else context.uiText())
        background = RippleDrawable(
            context.uiAccentRipple(70),
            roundedBackground(
                context,
                if (primary) context.uiPrimaryContainer() else context.uiSurface(),
                context.dp(14),
                if (primary) context.uiAccent() else context.uiOutline(),
            ),
            null,
        )
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun roundedBackground(context: Context, color: Int, radius: Int, stroke: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(context.dp(1), stroke)
        }

    private fun sizeWindow(dialog: Dialog, context: Context, bottomSheet: Boolean) {
        val window = dialog.window ?: return
        val screenWidth = context.resources.displayMetrics.widthPixels
        val width = if (bottomSheet) {
            minOf(context.dp(560), screenWidth - context.dp(16))
        } else {
            minOf(context.dp(480), screenWidth - context.dp(32))
        }
        window.setLayout(
            width,
            if (bottomSheet) WRAP else WRAP,
        )
        window.setGravity(if (bottomSheet) Gravity.BOTTOM else Gravity.CENTER)
    }

    private fun animateIn(parts: DialogParts) {
        parts.panel.apply {
            alpha = 0f
            if (parts.bottomSheet) translationY = context.dp(28).toFloat()
            else {
                scaleX = 0.97f
                scaleY = 0.97f
            }
            animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(190)
                .start()
        }
    }
}

class LessonlySelectionField internal constructor(
    context: Context,
    private val title: String,
    items: List<String>,
    initialSelectedIndex: Int,
    private val onSelected: (Int) -> Unit,
) : TextView(context) {
    private var options = items
    var selectedIndex: Int = 0
        private set

    init {
        require(items.isNotEmpty()) { "A selection field requires at least one option." }
        textSize = 14f
        setTextColor(context.uiText())
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
        minHeight = context.dp(48)
        background = RippleDrawable(
            context.uiAccentRipple(55),
            GradientDrawable().apply {
                setColor(context.uiSurfaceHigh())
                cornerRadius = context.dp(12).toFloat()
                setStroke(context.dp(1), context.uiOutline())
            },
            null,
        )
        isClickable = true
        isFocusable = true
        updateSelection(initialSelectedIndex)
        setOnClickListener {
            LessonlyDialogs.selection(context, title, options, selectedIndex) {
                updateSelection(it)
                onSelected(it)
            }
        }
    }

    fun updateOptions(items: List<String>, index: Int) {
        require(items.isNotEmpty()) { "A selection field requires at least one option." }
        options = items
        updateSelection(index)
    }

    private fun updateSelection(index: Int) {
        selectedIndex = index.coerceIn(options.indices)
        text = "${options[selectedIndex]}  ▾"
    }
}
