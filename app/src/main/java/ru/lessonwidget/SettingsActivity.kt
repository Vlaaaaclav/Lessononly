package ru.lessonwidget

import android.Manifest
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.time.format.DateTimeFormatter

class SettingsActivity : ThemedActivity() {

    private val retentionOptions = listOf(0, 7, 30, 90)
    private val reminderTimingOptions = listOf(0, 5, 10, 15, 30, 45, 60)
    private val calendarDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    private lateinit var paletteSpinner: Spinner
    private lateinit var scale: SeekBar
    private lateinit var scaleLabel: TextView
    private lateinit var widgetContentMode: Spinner
    private lateinit var hideFutureCountdown: CheckBox
    private lateinit var dailyScheduleRetention: Spinner
    private lateinit var themeMode: Spinner
    private lateinit var compactMode: CheckBox
    private lateinit var animations: CheckBox
    private lateinit var accentSpinner: Spinner
    private lateinit var backupStatus: TextView
    private lateinit var remindersEnabled: CheckBox
    private lateinit var lessonReminderTiming: Spinner
    private lateinit var eventReminderTiming: Spinner
    private lateinit var reminderSound: CheckBox
    private lateinit var reminderVibration: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val style = Store.widgetStyle(this)
        val appearance = Store.appAppearance(this)

        showScreen { root ->
            root.addView(screenHeader("Настройки", "Виджет, интерфейс и данные"))

            root.addView(sectionHeading("Виджеты"))
            val widgetCard = card()
            widgetCard.addView(label("Цветовая тема", 13f, topDp = 12))
            paletteSpinner = spinner(WidgetStyle.paletteNames).apply {
                setSelection(WidgetStyle.palettes.indexOfFirst {
                    it.backgroundStart == style.backgroundStart &&
                        it.backgroundEnd == style.backgroundEnd
                }.coerceAtLeast(0))
            }
            widgetCard.addView(paletteSpinner)
            widgetCard.addView(actionButton("Фон каждого экземпляра виджета") {
                configureWidgetInstance()
            })

            scaleLabel = label("Размер текста: ${(style.textScale * 100).toInt()}%", 13f, topDp = 12)
            widgetCard.addView(scaleLabel)
            scale = SeekBar(this).apply {
                max = 60
                progress = ((style.textScale * 100).toInt() - 80).coerceIn(0, max)
                progressTintList = ColorStateList.valueOf(uiAccent())
                thumbTintList = ColorStateList.valueOf(uiAccent())
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        scaleLabel.text = getString(R.string.widget_text_size, progress + 80)
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            widgetCard.addView(scale)
            widgetCard.addView(label("Содержимое виджета", 13f, topDp = 12))
            widgetContentMode = spinner(
                listOf("Только ближайший урок", "Урок + 1 следующий", "Урок + 2 следующих"),
            ).apply {
                setSelection(
                    when {
                        !style.showLater -> 0
                        style.laterCount == 1 -> 1
                        else -> 2
                    },
                )
            }
            widgetCard.addView(widgetContentMode)
            hideFutureCountdown = checkbox(
                "Скрывать таймер, если урок не сегодня",
                style.hideCountdownWhenNotToday,
            )
            widgetCard.addView(hideFutureCountdown)
            root.addView(widgetCard)

            root.addView(sectionHeading("Расписание"))
            val calendarCard = card()
            calendarCard.addView(label("Учебные каникулы", 14f, bold = true))
            SchoolCalendar.breaks.forEach { schoolBreak ->
                calendarCard.addView(
                    label(
                        "${schoolBreak.name}: ${schoolBreak.start.format(calendarDateFormat)}" +
                            " - ${schoolBreak.endInclusive.format(calendarDateFormat)}",
                        13f,
                        topDp = 6,
                    ),
                )
            }
            calendarCard.addView(label("Хранить прошедшие разовые изменения", 13f, topDp = 12))
            dailyScheduleRetention = spinner(
                listOf("До конца дня", "7 дней", "30 дней", "90 дней"),
            ).apply {
                setSelection(
                    retentionOptions.indexOf(Store.dailyScheduleRetentionDays(this@SettingsActivity)).coerceAtLeast(0),
                )
            }
            calendarCard.addView(dailyScheduleRetention)
            root.addView(calendarCard)

            root.addView(sectionHeading("Напоминания"))
            val reminderCard = card()
            remindersEnabled = checkbox("Напоминания включены", Store.remindersEnabled(this))
            lessonReminderTiming = reminderTimingSpinner(Store.lessonReminderMinutes(this))
            eventReminderTiming = reminderTimingSpinner(Store.eventReminderMinutes(this))
            reminderSound = checkbox("Звук", Store.reminderSoundEnabled(this))
            reminderVibration = checkbox("Вибрация", Store.reminderVibrationEnabled(this))
            reminderCard.addView(remindersEnabled)
            reminderCard.addView(label("Перед уроком", 13f, topDp = 8))
            reminderCard.addView(lessonReminderTiming)
            reminderCard.addView(label("Перед событием", 13f, topDp = 8))
            reminderCard.addView(eventReminderTiming)
            reminderCard.addView(reminderSound)
            reminderCard.addView(reminderVibration)
            root.addView(reminderCard)

            root.addView(sectionHeading("Внешний вид"))
            val appCard = card()
            appCard.addView(label("Тема приложения", 13f, topDp = 4))
            themeMode = spinner(listOf("Как в системе", "Светлая", "Тёмная")).apply {
                setSelection(appearance.themeMode.ordinal)
            }
            compactMode = checkbox("Компактный режим", appearance.compact)
            animations = checkbox("Анимации интерфейса", appearance.animations)
            appCard.addView(themeMode)
            appCard.addView(compactMode)
            appCard.addView(animations)
            appCard.addView(label("Акцентный цвет", 13f, topDp = 8))
            accentSpinner = spinner(AppAppearance.accentNames).apply {
                setSelection(appearance.accentIndex)
            }
            appCard.addView(accentSpinner)
            root.addView(appCard)

            root.addView(sectionHeading("NetSchool"))
            val diaryCard = card()
            diaryCard.addView(navigationTile(
                "◉",
                "Подключение NetSchool",
                "Авторизация, профиль ученика и управление сессией",
            ) {
                startActivity(Intent(this, NetSchoolActivity::class.java))
            })
            root.addView(diaryCard)

            root.addView(sectionHeading("Данные"))
            val backupCard = card()
            backupCard.addView(label("Сохрани или восстанови расписание и настройки.", 13f, topDp = 4))
            backupCard.addView(actionButton("Экспортировать в файл") { exportBackup() })
            backupCard.addView(actionButton("Импортировать из файла") { importBackup() })
            backupStatus = label("", 13f, topDp = 8)
            backupCard.addView(backupStatus)
            backupCard.addView(actionButton("Отменить последнее изменение") {
                backupStatus.text = if (Store.undoLastChange(this)) {
                    "Последнее изменение расписания или события отменено."
                } else {
                    "Нет изменений, которые можно отменить."
                }
            })
            root.addView(backupCard)

            val aboutCard = card()
            aboutCard.addView(label("О приложении", 18f, bold = true))
            val appVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "—"
            aboutCard.addView(label("Lessonly · версия $appVersion", 13f, topDp = 5)
                .apply { setTextColor(uiMutedText()) })
            root.addView(aboutCard)

            root.addView(actionButton("Сохранить настройки") { save() })
        }
    }

    private fun spinner(entries: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, entries)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(uiSurfaceHigh())
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), uiOutline())
        }
        setPadding(dp(10), 0, dp(10), 0)
    }

    private fun checkbox(title: String, checked: Boolean) = CheckBox(this).apply {
        text = title
        isChecked = checked
        setTextColor(uiText())
        buttonTintList = ColorStateList.valueOf(uiAccent())
    }

    private fun save() {
        val palette = WidgetStyle.palettes[paletteSpinner.selectedItemPosition]
        val contentMode = widgetContentMode.selectedItemPosition
        Store.saveWidgetStyle(
            this,
            palette.copy(
                textScale = (scale.progress + 80) / 100f,
                showLater = contentMode > 0,
                laterCount = if (contentMode == 1) 1 else 2,
                hideCountdownWhenNotToday = hideFutureCountdown.isChecked,
            ),
        )
        Store.saveAppAppearance(
            this,
            AppAppearance(
                darkMode = themeMode.selectedItemPosition == ThemeMode.DARK.ordinal,
                accentIndex = accentSpinner.selectedItemPosition,
                compact = compactMode.isChecked,
                animations = animations.isChecked,
                themeMode = ThemeMode.entries[themeMode.selectedItemPosition],
            ),
        )
        Store.saveDailyScheduleRetentionDays(
            this,
            retentionOptions[dailyScheduleRetention.selectedItemPosition],
        )
        if (remindersEnabled.isChecked &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATION_PERMISSION,
            )
            return
        }
        persistReminderSettings()
    }

    private fun persistReminderSettings() {
        Store.saveReminderSettings(
            this,
            remindersEnabled.isChecked,
            reminderTimingOptions[lessonReminderTiming.selectedItemPosition],
            reminderTimingOptions[eventReminderTiming.selectedItemPosition],
            reminderSound.isChecked,
            reminderVibration.isChecked,
        )
        requestWidgetRefresh(this)

        Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun reminderTimingSpinner(selectedMinutes: Int) = spinner(
        reminderTimingOptions.map { minutes ->
            if (minutes == 0) "В момент начала" else "За $minutes мин."
        },
    ).apply {
        setSelection(reminderTimingOptions.indexOf(selectedMinutes).coerceAtLeast(0))
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATION_PERMISSION) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            persistReminderSettings()
        } else {
            remindersEnabled.isChecked = false
            persistReminderSettings()
            Toast.makeText(this, "Разрешение на уведомления не выдано", Toast.LENGTH_LONG).show()
        }
    }

    private fun configureWidgetInstance() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(
            ComponentName(this, LessonWidgetProvider::class.java),
        )
        if (ids.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("Сначала добавь виджет на главный экран.")
                .setPositiveButton("Понятно", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Выбери виджет")
            .setItems(ids.mapIndexed { index, id -> "Виджет ${index + 1} · ID $id" }.toTypedArray()) { _, index ->
                startActivity(
                    Intent(this, WidgetConfigActivity::class.java)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, ids[index]),
                )
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun exportBackup() {
        AlertDialog.Builder(this)
            .setTitle("Формат резервной копии")
            .setItems(
                arrayOf(
                    "Lessonly (.lessonly) · полный бинарный архив",
                    "Совместимый JSON (.json)",
                ),
            ) { _, choice ->
                if (choice == 0) {
                    launchBackupExport(lessonly = true)
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("Экспорт в старый формат")
                        .setMessage(
                            "JSON совместим со старыми версиями Lessonly, но не сохраняет данные " +
                                "изображений фона виджетов и бинарные расширения нового формата.",
                        )
                        .setPositiveButton("Экспортировать JSON") { _, _ ->
                            launchBackupExport(lessonly = false)
                        }
                        .setNegativeButton("Отмена", null)
                        .show()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun launchBackupExport(lessonly: Boolean) {
        startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (lessonly) "application/octet-stream" else "application/json"
                putExtra(Intent.EXTRA_TITLE, if (lessonly) "lessonly-backup.lessonly" else "lessonwidget-backup.json")
            },
            if (lessonly) REQUEST_EXPORT_LESSONLY else REQUEST_EXPORT_JSON,
        )
    }

    private fun importBackup() {
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf(
                        "application/vnd.lessonly.backup",
                        "application/octet-stream",
                        "application/json",
                    ),
                )
            },
            REQUEST_IMPORT,
        )
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        try {
            when (requestCode) {
                REQUEST_EXPORT_LESSONLY, REQUEST_EXPORT_JSON -> {
                    val content = if (requestCode == REQUEST_EXPORT_LESSONLY) {
                        Store.exportLessonly(this)
                    } else {
                        Store.exportBackup(this).toByteArray(Charsets.UTF_8)
                    }
                    contentResolver.openOutputStream(data.data!!, "wt")?.use {
                        it.write(content)
                    } ?: throw IllegalStateException("Не удалось открыть файл для записи.")
                    backupStatus.text = if (requestCode == REQUEST_EXPORT_LESSONLY) {
                        "Полная резервная копия .lessonly сохранена."
                    } else {
                        "Совместимая JSON-копия сохранена без изображений фона виджетов."
                    }
                }
                REQUEST_IMPORT -> {
                    val content = contentResolver.openInputStream(data.data!!)?.use {
                        it.readBounded(LessonlyFileFormat.MAX_FILE_SIZE)
                    } ?: throw IllegalStateException("Не удалось открыть файл.")
                    val preview = Store.previewBackup(content)
                    AlertDialog.Builder(this)
                        .setTitle("Предпросмотр резервной копии")
                        .setMessage(preview.summary())
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Восстановить") { _, _ ->
                            try {
                                Store.importBackup(this, content)
                                backupStatus.text = "Данные восстановлены. Перезапусти приложение для применения темы."
                                Toast.makeText(this, "Резервная копия восстановлена", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                backupStatus.text = getString(
                                    R.string.backup_error,
                                    e.message ?: getString(R.string.backup_processing_error),
                                )
                            }
                        }
                        .show()
                }
            }
        } catch (e: Exception) {
            backupStatus.text = getString(
                R.string.backup_error,
                e.message ?: getString(R.string.backup_processing_error),
            )
        }
    }

    private fun java.io.InputStream.readBounded(maxBytes: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "Файл резервной копии превышает допустимый размер." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private companion object {
        const val REQUEST_EXPORT_LESSONLY = 4002
        const val REQUEST_IMPORT = 4003
        const val REQUEST_NOTIFICATION_PERMISSION = 4004
        const val REQUEST_EXPORT_JSON = 4005
    }
}
