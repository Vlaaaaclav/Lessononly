package ru.lessonwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class WidgetConfigActivity : ComponentActivity() {
    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importImage(uri)
    }

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var config = WidgetBackground()
    private val stagedImageFiles = mutableListOf<File>()
    private var savedSuccessfully = false
    private lateinit var typePicker: Spinner
    private lateinit var colorFields: LinearLayout
    private lateinit var secondColorField: EditText
    private lateinit var firstColorField: EditText
    private lateinit var directionPicker: Spinner
    private lateinit var directionRow: LinearLayout
    private lateinit var imageRow: LinearLayout
    private lateinit var imageStatus: TextView
    private lateinit var imagePreview: ImageView
    private lateinit var colorPreview: View
    private lateinit var alphaSlider: SeekBar
    private lateinit var alphaLabel: TextView
    private lateinit var errorText: TextView
    private lateinit var classPicker: Spinner

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(
            if (Store.appAppearance(this).darkMode) R.style.AppThemeDark else R.style.AppThemeLight,
        )
        super.onCreate(savedInstanceState)
        appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        setResult(
            Activity.RESULT_CANCELED,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            Toast.makeText(this, "Не удалось определить экземпляр виджета.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        config = Store.widgetBackground(this, appWidgetId)
        buildScreen()
    }

    override fun onDestroy() {
        if (!savedSuccessfully) stagedImageFiles.forEach(File::delete)
        super.onDestroy()
    }

    private fun buildScreen() {
        showScreen(selectedSection = MainSection.MORE) { root ->
            root.addView(
                screenHeader(
                    "Настройки виджета",
                    "Класс и оформление настраиваются отдельно для этого экземпляра.",
                ),
            )
            val classCard = card()
            classCard.addView(label("Класс расписания", 14f, bold = true))
            val classes = Store.schoolClasses(this)
            classPicker = Spinner(this).apply {
                adapter = adapter(classes.map { it.name })
                setSelection(classes.indexOfFirst { it.id == Store.widgetClassId(this@WidgetConfigActivity, appWidgetId) }
                    .coerceAtLeast(0))
            }
            classCard.addView(classPicker)
            root.addView(classCard)

            val backgroundCard = card()
            backgroundCard.addView(label("Тип фона", 14f, bold = true))
            typePicker = Spinner(this).apply {
                adapter = adapter(listOf("Стандартный", "Однотонный", "Градиент", "Изображение", "Прозрачный"))
                setSelection(config.type.ordinal)
            }
            backgroundCard.addView(typePicker)

            colorFields = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            firstColorField = colorInput(formatColor(config.colorStart))
            colorFields.addView(label("Цвет", 13f, topDp = 8))
            colorFields.addView(firstColorField)
            secondColorField = colorInput(formatColor(config.colorEnd))
            colorFields.addView(label("Второй цвет", 13f, topDp = 8))
            colorFields.addView(secondColorField)
            backgroundCard.addView(colorFields)

            directionRow = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(label("Направление градиента", 13f, topDp = 8))
                directionPicker = Spinner(this@WidgetConfigActivity).apply {
                    adapter = adapter(listOf("Горизонтально", "Вертикально", "По диагонали"))
                    setSelection(config.direction.ordinal)
                }
                addView(directionPicker)
            }
            backgroundCard.addView(directionRow)

            imageRow = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                imageStatus = label("Изображение не выбрано", 13f, topDp = 8)
                addView(imageStatus)
                addView(actionButton("Выбрать изображение") {
                    imagePicker.launch("image/*")
                })
                imagePreview = ImageView(this@WidgetConfigActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(150),
                    ).apply { topMargin = dp(8) }
                }
                addView(imagePreview)
            }
            backgroundCard.addView(imageRow)

            colorPreview = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(64),
                ).apply { topMargin = dp(12) }
            }
            backgroundCard.addView(colorPreview)
            alphaLabel = label("Непрозрачность: ${config.alpha * 100 / 255}%", 13f, topDp = 8)
            backgroundCard.addView(alphaLabel)
            alphaSlider = SeekBar(this).apply {
                max = 255
                progress = config.alpha
            }
            backgroundCard.addView(alphaSlider)
            errorText = label("", 13f, topDp = 6).apply { setTextColor(uiError()) }
            backgroundCard.addView(errorText)
            root.addView(backgroundCard)
            root.addView(actionButton("Сохранить для этого виджета") { save() })
        }

        typePicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                config = config.copy(type = WidgetBackgroundType.entries[position])
                updateVisibility()
                updatePreview()
            }
        }
        alphaSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                config = config.copy(alpha = progress)
                alphaLabel.text = "Непрозрачность: ${progress * 100 / 255}%"
                updatePreview()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        directionPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                config = config.copy(direction = GradientDirection.entries[position])
                updatePreview()
            }
        }
        val colorWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updatePreview()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        }
        firstColorField.addTextChangedListener(colorWatcher)
        secondColorField.addTextChangedListener(colorWatcher)
        updateVisibility()
        renderImagePreview()
        updatePreview()
    }

    private fun updateVisibility() {
        val solid = config.type == WidgetBackgroundType.SOLID
        val gradient = config.type == WidgetBackgroundType.GRADIENT
        colorFields.visibility = if (solid || gradient) View.VISIBLE else View.GONE
        secondColorField.visibility = if (gradient) View.VISIBLE else View.GONE
        colorFields.getChildAt(2).visibility = if (gradient) View.VISIBLE else View.GONE
        directionRow.visibility = if (gradient) View.VISIBLE else View.GONE
        imageRow.visibility = if (config.type == WidgetBackgroundType.IMAGE) View.VISIBLE else View.GONE
        colorPreview.visibility = if (solid || gradient || config.type == WidgetBackgroundType.TRANSPARENT) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun updatePreview() {
        val first = parseColor(firstColorField.text.toString()) ?: config.colorStart
        val second = parseColor(secondColorField.text.toString()) ?: config.colorEnd
        config = config.copy(colorStart = first, colorEnd = second)
        val orientation = when (config.direction) {
            GradientDirection.HORIZONTAL -> GradientDrawable.Orientation.LEFT_RIGHT
            GradientDirection.VERTICAL -> GradientDrawable.Orientation.TOP_BOTTOM
            GradientDirection.DIAGONAL -> GradientDrawable.Orientation.TL_BR
        }
        colorPreview.background = when (config.type) {
            WidgetBackgroundType.SOLID -> GradientDrawable().apply {
                setColor(first)
                cornerRadius = dp(12).toFloat()
            }
            WidgetBackgroundType.GRADIENT -> GradientDrawable(orientation, intArrayOf(first, second)).apply {
                cornerRadius = dp(12).toFloat()
            }
            WidgetBackgroundType.TRANSPARENT -> GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(1), uiOutline())
                cornerRadius = dp(12).toFloat()
            }
            else -> null
        }
        colorPreview.alpha = config.alpha / 255f
        imagePreview.alpha = config.alpha / 255f
    }

    private fun save() {
        val first = if (config.type == WidgetBackgroundType.SOLID ||
            config.type == WidgetBackgroundType.GRADIENT
        ) {
            parseColor(firstColorField.text.toString())
        } else {
            config.colorStart
        }
        val second = if (config.type == WidgetBackgroundType.GRADIENT) {
            parseColor(secondColorField.text.toString())
        } else {
            config.colorEnd
        }
        if (first == null || second == null) {
            errorText.text = "Введи цвет в формате #RRGGBB или #AARRGGBB."
            return
        }
        val updated = config.copy(
            colorStart = first,
            colorEnd = second,
            imageFileName = config.imageFileName.takeIf { config.type == WidgetBackgroundType.IMAGE },
        )
        if (updated.type == WidgetBackgroundType.IMAGE &&
            updated.imageFileName?.let { File(filesDir, "widget-backgrounds/$it").isFile } != true
        ) {
            errorText.text = "Изображение недоступно. Выбери его снова."
            return
        }
        val selectedClass = Store.schoolClasses(this).getOrNull(classPicker.selectedItemPosition)
        if (selectedClass == null) {
            errorText.text = "Выбери класс для виджета."
            return
        }
        try {
            Store.saveWidgetBackground(this, appWidgetId, updated)
            Store.saveWidgetClassId(this, appWidgetId, selectedClass.id)
        } catch (error: IllegalArgumentException) {
            errorText.text = error.message ?: "Не удалось сохранить фон."
            return
        }
        stagedImageFiles.filter { it.name != updated.imageFileName }.forEach(File::delete)
        savedSuccessfully = true
        setResult(
            Activity.RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )
        finish()
    }

    private fun importImage(uri: Uri) {
        val directory = File(filesDir, "widget-backgrounds")
        if (!directory.exists() && !directory.mkdirs()) {
            showImageError(IOException("Не удалось создать папку для изображений."))
            return
        }
        val destination = File(directory, "widget_${appWidgetId}_${System.currentTimeMillis()}.jpg")
        val source = try {
            File.createTempFile("widget_${appWidgetId}_", ".source", directory)
        } catch (error: IOException) {
            showImageError(error)
            return
        }
        val temporary = try {
            File.createTempFile("widget_${appWidgetId}_", ".jpg", directory)
        } catch (error: IOException) {
            source.delete()
            showImageError(error)
            return
        }
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                source.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("Система не предоставила доступ к выбранному изображению.")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("Выбранный файл не является изображением.")
            }
            var sampleSize = 1
            while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > 1024) {
                sampleSize *= 2
            }
            val bitmap = BitmapFactory.decodeFile(
                source.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize },
            ) ?: throw IOException("Не удалось прочитать изображение.")
            try {
                temporary.outputStream().use { output ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                        throw IOException("Не удалось сохранить изображение.")
                    }
                }
            } finally {
                bitmap.recycle()
            }
            Files.move(
                temporary.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
            stagedImageFiles += destination
            config = config.copy(type = WidgetBackgroundType.IMAGE, imageFileName = destination.name)
            typePicker.setSelection(WidgetBackgroundType.IMAGE.ordinal)
            imageStatus.text = "Изображение сохранено локально."
            errorText.text = ""
            renderImagePreview()
            updateVisibility()
        } catch (error: IOException) {
            showImageError(error)
        } catch (error: SecurityException) {
            showImageError(IOException("Нет доступа к выбранному изображению.", error))
        } finally {
            source.delete()
            temporary.delete()
        }
    }

    private fun showImageError(error: IOException) {
        errorText.text = error.message ?: "Не удалось обработать изображение."
        Toast.makeText(this, errorText.text, Toast.LENGTH_LONG).show()
    }

    private fun renderImagePreview() {
        val name = config.imageFileName ?: return
        val file = File(filesDir, "widget-backgrounds/$name")
        val bitmap = file.takeIf(File::isFile)?.let { BitmapFactory.decodeFile(it.absolutePath) }
        if (bitmap == null) {
            imageStatus.text = "Изображение недоступно. Выбери его снова."
            imagePreview.setImageDrawable(null)
        } else {
            imageStatus.text = "Локальное изображение выбрано."
            imagePreview.setImageBitmap(bitmap)
        }
    }

    private fun colorInput(value: String) = inputField("#RRGGBB").apply {
        setText(value)
        inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }

    private fun parseColor(value: String): Int? =
        try {
            Color.parseColor(value.trim())
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun formatColor(color: Int): String = "#%06X".format(0xFFFFFF and color)

    private fun adapter(entries: List<String>) = ArrayAdapter(
        this,
        android.R.layout.simple_spinner_dropdown_item,
        entries,
    )
}
