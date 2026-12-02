package ru.lessonwidget

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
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
    private val calendarDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    private lateinit var paletteSpinner: Spinner
    private lateinit var scale: SeekBar
    private lateinit var scaleLabel: TextView
    private lateinit var widgetContentMode: Spinner
    private lateinit var hideFutureCountdown: CheckBox
    private lateinit var reminders: CheckBox
    private lateinit var lessonTiming: Spinner
    private lateinit var eventTiming: Spinner
    private lateinit var sound: CheckBox
    private lateinit var vibration: CheckBox
    private lateinit var dailyScheduleRetention: Spinner
    private lateinit var darkMode: CheckBox
    private lateinit var compactMode: CheckBox
    private lateinit var animations: CheckBox
    private lateinit var accentSpinner: Spinner
    private lateinit var backupStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val style = Store.widgetStyle(this)
        val appearance = Store.appAppearance(this)

        showScreen { root ->
            root.addView(screenHeader("Настройки", "Виджет, интерфейс и напоминания"))

            val widgetCard = card()
            widgetCard.addView(label("Виджет", 18f, bold = true))
            widgetCard.addView(label("Цветовая тема", 13f, topDp = 12))
            paletteSpinner = spinner(WidgetStyle.paletteNames).apply {
                setSelection(WidgetStyle.palettes.indexOfFirst {
                    it.backgroundStart == style.backgroundStart &&
                        it.backgroundEnd == style.backgroundEnd
                }.coerceAtLeast(0))
            }
            widgetCard.addView(paletteSpinner)

            scaleLabel = label("Размер текста: ${(style.textScale * 100).toInt()}%", 13f, topDp = 12)
            widgetCard.addView(scaleLabel)
            scale = SeekBar(this).apply {
                max = 60
                progress = ((style.textScale * 100).toInt() - 80).coerceIn(0, max)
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

            val calendarCard = card()
            calendarCard.addView(label("Каникулы 2025-26", 18f, bold = true))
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
            root.addView(calendarCard)

            val appCard = card()
            appCard.addView(label("Внешний вид приложения", 18f, bold = true))
            darkMode = checkbox("Тёмная тема", appearance.darkMode)
            compactMode = checkbox("Компактный режим", appearance.compact)
            animations = checkbox("Анимации интерфейса", appearance.animations)
            appCard.addView(darkMode)
            appCard.addView(compactMode)
            appCard.addView(animations)
            appCard.addView(label("Акцентный цвет", 13f, topDp = 8))
            accentSpinner = spinner(AppAppearance.accentNames).apply {
                setSelection(appearance.accentIndex)
            }
            appCard.addView(accentSpinner)
            appCard.addView(label("Хранить прошедшие разовые изменения", 13f, topDp = 12))
            dailyScheduleRetention = spinner(
                listOf("До конца дня", "7 дней", "30 дней", "90 дней"),
            ).apply {
                setSelection(
                    retentionOptions.indexOf(Store.dailyScheduleRetentionDays(this@SettingsActivity)).coerceAtLeast(0),
                )
            }
            appCard.addView(dailyScheduleRetention)
            root.addView(appCard)

            val reminderCard = card()
            reminderCard.addView(label("Напоминания", 18f, bold = true))
            reminders = checkbox("Включить уведомления", Store.remindersEnabled(this))
            reminderCard.addView(reminders)
            reminderCard.addView(label("Перед уроками", 13f, topDp = 8))
            lessonTiming = timingSpinner(Store.lessonReminderMinutes(this))
            reminderCard.addView(lessonTiming)
            reminderCard.addView(label("Перед дополнительными занятиями", 13f, topDp = 8))
            eventTiming = timingSpinner(Store.eventReminderMinutes(this))
            reminderCard.addView(eventTiming)
            sound = checkbox("Звук", Store.reminderSoundEnabled(this))
            vibration = checkbox("Вибрация", Store.reminderVibrationEnabled(this))
            reminderCard.addView(sound)
            reminderCard.addView(vibration)
            root.addView(reminderCard)

            val backupCard = card()
            backupCard.addView(label("Резервная копия", 18f, bold = true))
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

            root.addView(actionButton("Сохранить настройки") { save() })
        }
    }

    private fun spinner(entries: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, entries)
    }

    private fun checkbox(title: String, checked: Boolean) = CheckBox(this).apply {
        text = title
        isChecked = checked
        setTextColor(if (Store.appAppearance(this@SettingsActivity).darkMode) 0xFFE9EEFF.toInt() else 0xFF192235.toInt())
    }

    private fun timingSpinner(minutes: Int) = spinner(timingLabels).apply {
        setSelection(timingValues.indexOf(minutes).coerceAtLeast(0))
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
                darkMode = darkMode.isChecked,
                accentIndex = accentSpinner.selectedItemPosition,
                compact = compactMode.isChecked,
                animations = animations.isChecked,
            ),
        )
        Store.saveDailyScheduleRetentionDays(
            this,
            retentionOptions[dailyScheduleRetention.selectedItemPosition],
        )
        requestWidgetRefresh(this)

        if (reminders.isChecked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        saveReminderSettings(reminders.isChecked)
        Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun saveReminderSettings(enabled: Boolean) {
        Store.saveReminderSettings(
            this,
            enabled,
            timingValues[lessonTiming.selectedItemPosition],
            timingValues[eventTiming.selectedItemPosition],
            sound.isChecked,
            vibration.isChecked,
        )
    }

    private fun exportBackup() {
        startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "lessonwidget-backup.json")
            },
            REQUEST_EXPORT,
        )
    }

    private fun importBackup() {
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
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
                REQUEST_EXPORT -> {
                    val content = Store.exportBackup(this)
                    contentResolver.openOutputStream(data.data!!)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(content)
                    } ?: throw IllegalStateException("Не удалось открыть файл для записи.")
                    backupStatus.text = "Резервная копия сохранена."
                }
                REQUEST_IMPORT -> {
                    val content = contentResolver.openInputStream(data.data!!)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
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

    @Deprecated("Deprecated in Android")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATIONS) return
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        saveReminderSettings(granted)
        if (!granted) {
            reminders.isChecked = false
            Toast.makeText(this, "Разреши уведомления в настройках Android, чтобы получать напоминания.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Напоминания включены", Toast.LENGTH_SHORT).show()
        finish()
    }

    private companion object {
        const val REQUEST_NOTIFICATIONS = 4001
        const val REQUEST_EXPORT = 4002
        const val REQUEST_IMPORT = 4003
        val timingValues = listOf(0, 5, 10, 15)
        val timingLabels = listOf("В начале", "За 5 минут", "За 10 минут", "За 15 минут")
    }
}
