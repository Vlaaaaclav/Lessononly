package ru.lessonwidget

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

class ClassPickerActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val classes = Store.schoolClasses(this)
        val selectedId = Store.selectedClassId(this)
        showScreen(selectedSection = MainSection.SCHEDULE) { root ->
            root.addView(
                screenHeader(
                    "Выбор класса",
                    "Расписания и события каждого класса хранятся отдельно.",
                ) { finish() },
            )
            classes.groupBy { it.grade }.toSortedMap().forEach { (grade, parallel) ->
                val gradeCard = card()
                gradeCard.addView(label("$grade класс", 15f, bold = true))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                }
                parallel.forEach { schoolClass ->
                    val selected = schoolClass.id == selectedId
                    row.addView(
                        TextView(this).apply {
                            text = schoolClass.name
                            textSize = 15f
                            gravity = Gravity.CENTER
                            setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (selected) Color.WHITE else uiText())
                            setPadding(dp(16), dp(12), dp(16), dp(12))
                            background = GradientDrawable().apply {
                                setColor(if (selected) uiAccent() else uiSurfaceHigh())
                                cornerRadius = dp(14).toFloat()
                                if (selected) setStroke(dp(1), uiAccent())
                            }
                            isClickable = true
                            isFocusable = true
                            contentDescription = "${schoolClass.name}${if (selected) ", выбран" else ""}"
                            setOnClickListener {
                                Store.selectClass(this@ClassPickerActivity, schoolClass.id)
                                setResult(RESULT_OK)
                                finish()
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                0,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                1f,
                            ).apply {
                                marginEnd = dp(8)
                            }
                        },
                    )
                }
                gradeCard.addView(row)
                root.addView(gradeCard)
            }
        }
    }
}
