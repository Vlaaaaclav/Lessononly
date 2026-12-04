package ru.lessonwidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lessonwidget.ui.LessonlyMaterialTheme
import ru.lessonwidget.ui.SettingsScreen
import ru.lessonwidget.ui.SettingsUiState
import ru.lessonwidget.ui.lessonlyPalette
import java.time.format.DateTimeFormatter

class SettingsActivity : ThemedActivity() {

    private val retentionOptions = listOf(0, 7, 30, 90)
    private val reminderTimingOptions = listOf(0, 5, 10, 15, 30, 45, 60)
    private val calendarDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    private lateinit var palettePicker: TextView
    private lateinit var scale: SeekBar
    private lateinit var scaleLabel: TextView
    private lateinit var widgetContentPicker: TextView
    private lateinit var hideFutureCountdown: CheckBox
    private lateinit var dailyScheduleRetentionPicker: TextView
    private lateinit var themeModePicker: TextView
    private lateinit var compactMode: CheckBox
    private lateinit var animations: CheckBox
    private lateinit var accentPicker: TextView
    private lateinit var navigationStylePicker: TextView
    private lateinit var backupStatus: TextView
    private lateinit var remindersEnabled: CheckBox
    private lateinit var lessonReminderPicker: TextView
    private lateinit var eventReminderPicker: TextView
    private lateinit var reminderSound: CheckBox
    private lateinit var reminderVibration: CheckBox
    private var currentCategory: String? = null
    private var selectedPaletteIndex = 0
    private var selectedWidgetContentMode = 0
    private var selectedRetentionIndex = 0
    private var selectedThemeMode = 0
    private var selectedAccentIndex = 0
    private var selectedNavigationStyle = NavigationStyle.BLURRED_TRANSPARENT.ordinal
    private var selectedLessonReminderIndex = 0
    private var selectedEventReminderIndex = 0
    private val drafts = mutableMapOf<String, SettingsDraft>()
    private var composeState by mutableStateOf(SettingsUiState())
    private var pendingImportContent: ByteArray? = null
    private var pendingPermissionSave = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val category = savedInstanceState?.getString(STATE_CATEGORY)
            ?: intent.getStringExtra(EXTRA_CATEGORY)
        currentCategory = category?.takeIf { it in categoryKeys }
        composeState = composeState.copy(category = currentCategory)
        renderComposeSettings()
        loadComposeSettings()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (currentCategory != null) showCategories() else super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_CATEGORY, currentCategory)
        super.onSaveInstanceState(outState)
    }

    private fun showCategories() {
        currentCategory = null
        composeState = composeState.copy(category = null)
        renderComposeSettings()
    }

    private fun showCategory(category: String) {
        require(category in categoryKeys)
        currentCategory = category
        composeState = composeState.copy(category = category)
        renderComposeSettings()
    }

    private fun renderComposeSettings() {
        val palette = lessonlyPalette()
        showScreen(selectedSection = MainSection.MORE) { root ->
            root.addView(
                ComposeView(this).apply {
                    setContent {
                        LessonlyMaterialTheme(palette) {
                            SettingsScreen(
                                state = composeState,
                                onStateChange = {
                                    currentCategory = it.category
                                    composeState = it
                                },
                                onBack = ::showCategories,
                                onOpenProfiles = {
                                    startActivity(Intent(this@SettingsActivity, ScheduleProfilesActivity::class.java))
                                },
                                onManageAccount = {
                                    startActivity(Intent(this@SettingsActivity, NetSchoolActivity::class.java))
                                },
                                onSaveAppearance = ::saveComposeAppearance,
                                onSaveWidgets = ::saveComposeWidgets,
                                onOpenWidgetPicker = ::openComposeWidgetPicker,
                                onChooseWidget = ::chooseComposeWidget,
                                onSaveSchedule = ::saveComposeSchedule,
                                onSaveNotifications = ::saveComposeNotifications,
                                onExport = ::launchComposeExport,
                                onImport = ::launchComposeImport,
                                onUndo = ::undoComposeChange,
                                onConfirmImport = ::confirmComposeImport,
                                onDismissImport = ::dismissComposeImport,
                            )
                        }
                    }
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    private fun loadComposeSettings() {
        lifecycleScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val appearance = Store.appAppearance(this@SettingsActivity)
                    val widgetStyle = Store.widgetStyle(this@SettingsActivity)
                    val accountStatus = try {
                        val session = NetSchoolAuthRepository(applicationContext).currentSession()
                        when {
                            session == null -> "Аккаунт не подключён."
                            session.selectedProfileId == null ->
                                "Сессия сохранена, но ученик не выбран. Открой управление аккаунтом."
                            else ->
                                "Сессия и выбранный ученик сохранены. Актуальность подключения проверяется на экране аккаунта."
                        }
                    } catch (error: NetSchoolAuthException) {
                        "Не удалось прочитать состояние сессии: ${error.message ?: "ошибка хранилища"}"
                    }
                    val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
                    SettingsUiState(
                        category = currentCategory,
                        appearance = appearance,
                        widgetPaletteIndex = WidgetStyle.palettes.indexOfFirst {
                            it.backgroundStart == widgetStyle.backgroundStart &&
                                it.backgroundEnd == widgetStyle.backgroundEnd
                        }.coerceAtLeast(0),
                        widgetTextScalePercent = (widgetStyle.textScale * 100).toInt().coerceIn(80, 140),
                        widgetContentMode = when {
                            !widgetStyle.showLater -> 0
                            widgetStyle.laterCount == 1 -> 1
                            else -> 2
                        },
                        hideFutureCountdown = widgetStyle.hideCountdownWhenNotToday,
                        retentionDays = Store.dailyScheduleRetentionDays(this@SettingsActivity),
                        schoolBreaks = SchoolCalendar.breaks,
                        remindersEnabled = Store.remindersEnabled(this@SettingsActivity),
                        lessonReminderMinutes = Store.lessonReminderMinutes(this@SettingsActivity),
                        eventReminderMinutes = Store.eventReminderMinutes(this@SettingsActivity),
                        reminderSound = Store.reminderSoundEnabled(this@SettingsActivity),
                        reminderVibration = Store.reminderVibrationEnabled(this@SettingsActivity),
                        accountStatus = accountStatus,
                        versionName = version,
                        isLoading = false,
                    )
                }
                composeState = loaded.copy(
                    category = currentCategory,
                    backupStatus = composeState.backupStatus,
                )
            } catch (error: Exception) {
                composeState = composeState.copy(isLoading = false)
                showSettingsError(error)
            }
        }
    }

    private fun saveComposeAppearance() {
        lifecycleScope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    val previous = Store.appAppearance(this@SettingsActivity)
                    Store.saveAppAppearance(this@SettingsActivity, composeState.appearance)
                    previous != Store.appAppearance(this@SettingsActivity)
                }
                Toast.makeText(this@SettingsActivity, "Внешний вид сохранён", Toast.LENGTH_SHORT).show()
                if (changed) recreate()
            } catch (error: Exception) {
                showSettingsError(error)
            }
        }
    }

    private fun saveComposeWidgets() {
        val state = composeState
        val palette = WidgetStyle.palettes.getOrNull(state.widgetPaletteIndex)
            ?: return showSettingsError(IllegalArgumentException("Выбрана неизвестная тема виджета."))
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.saveWidgetStyle(
                        this@SettingsActivity,
                        palette.copy(
                            textScale = state.widgetTextScalePercent / 100f,
                            showLater = state.widgetContentMode > 0,
                            laterCount = if (state.widgetContentMode == 1) 1 else 2,
                            hideCountdownWhenNotToday = state.hideFutureCountdown,
                        ),
                    )
                    requestWidgetRefresh(this@SettingsActivity)
                }
                Toast.makeText(this@SettingsActivity, "Настройки виджетов сохранены", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                showSettingsError(error)
            }
        }
    }

    private fun openComposeWidgetPicker() {
        val ids = AppWidgetManager.getInstance(this).getAppWidgetIds(
            ComponentName(this, LessonWidgetProvider::class.java),
        ).toList()
        if (ids.isEmpty()) {
            Toast.makeText(this, "Сначала добавь виджет на главный экран.", Toast.LENGTH_LONG).show()
            return
        }
        composeState = composeState.copy(widgetIds = ids, widgetPickerVisible = true)
    }

    private fun chooseComposeWidget(appWidgetId: Int) {
        composeState = composeState.copy(widgetPickerVisible = false)
        startActivity(
            Intent(this, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )
    }

    private fun saveComposeSchedule() {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.saveDailyScheduleRetentionDays(this@SettingsActivity, composeState.retentionDays)
                }
                Toast.makeText(this@SettingsActivity, "Настройки расписания сохранены", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                showSettingsError(error)
            }
        }
    }

    private fun saveComposeNotifications() {
        if (composeState.remindersEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingPermissionSave = true
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATION_PERMISSION,
            )
            return
        }
        persistComposeReminderSettings()
    }

    private fun persistComposeReminderSettings() {
        val state = composeState
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.saveReminderSettings(
                        this@SettingsActivity,
                        state.remindersEnabled,
                        state.lessonReminderMinutes,
                        state.eventReminderMinutes,
                        state.reminderSound,
                        state.reminderVibration,
                    )
                }
                Toast.makeText(this@SettingsActivity, "Настройки уведомлений сохранены", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                showSettingsError(error)
            }
        }
    }

    private fun launchComposeExport(lessonly: Boolean) = launchBackupExport(lessonly)

    private fun launchComposeImport() = importBackup()

    private fun undoComposeChange() {
        lifecycleScope.launch {
            try {
                val undone = withContext(Dispatchers.IO) {
                    Store.undoLastChange(this@SettingsActivity)
                }
                composeState = composeState.copy(
                    backupStatus = if (undone) {
                        "Последнее изменение расписания или события отменено."
                    } else {
                        "Нет изменений, которые можно отменить."
                    },
                )
            } catch (error: Exception) {
                showSettingsError(error)
            }
        }
    }

    private fun confirmComposeImport() {
        val content = pendingImportContent
        if (content == null) {
            dismissComposeImport()
            showSettingsError(IllegalStateException("Файл резервной копии не загружен. Выбери его снова."))
            return
        }
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.importBackup(this@SettingsActivity, content)
                }
                pendingImportContent = null
                composeState = composeState.copy(
                    importPreview = null,
                    backupStatus = "Данные восстановлены. Перезапусти приложение для применения темы.",
                )
                Toast.makeText(this@SettingsActivity, "Резервная копия восстановлена", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                pendingImportContent = null
                composeState = composeState.copy(importPreview = null)
                showSettingsError(error)
            }
        }
    }

    private fun dismissComposeImport() {
        pendingImportContent = null
        composeState = composeState.copy(importPreview = null)
    }

    private fun showSettingsError(error: Exception) {
        val message = error.message?.takeIf(String::isNotBlank) ?: "Неизвестная ошибка."
        composeState = composeState.copy(backupStatus = "Ошибка: $message")
        Toast.makeText(this, "Не удалось выполнить действие: $message", Toast.LENGTH_LONG).show()
    }

    private fun renderAppearance(root: LinearLayout) {
        val appearance = Store.appAppearance(this)
        val draft = drafts[CATEGORY_APPEARANCE] as? AppearanceDraft
        selectedThemeMode = draft?.themeMode ?: appearance.themeMode.ordinal
        selectedAccentIndex = draft?.accentIndex ?: appearance.accentIndex
        selectedNavigationStyle = draft?.navigationStyle ?: appearance.navigationStyle.ordinal
        val card = card()
        card.addView(label("Цветовая тема", 13f))
        themeModePicker = selectionPicker(
            listOf("Как в системе", "Светлая", "Тёмная"),
            selectedThemeMode,
        ) { selectedThemeMode = it }
        card.addView(themeModePicker)
        compactMode = checkbox("Компактный режим", draft?.compact ?: appearance.compact)
        animations = checkbox("Анимации интерфейса", draft?.animations ?: appearance.animations)
        card.addView(compactMode)
        card.addView(animations)
        card.addView(label("Акцентный цвет", 13f, topDp = 8))
        accentPicker = selectionPicker(AppAppearance.accentNames, selectedAccentIndex) {
            selectedAccentIndex = it
        }
        card.addView(accentPicker)
        card.addView(label("Нижняя навигация", 13f, topDp = 8))
        navigationStylePicker = selectionPicker(
            listOf("Прозрачная с размытием", "Непрозрачная"),
            selectedNavigationStyle,
        ) { selectedNavigationStyle = it }
        card.addView(navigationStylePicker)
        root.addView(card)
        root.addView(actionButton("Сохранить внешний вид") { saveAppearance() })
    }

    private fun renderWidgets(root: LinearLayout) {
        val style = Store.widgetStyle(this)
        val draft = drafts[CATEGORY_WIDGETS] as? WidgetsDraft
        selectedPaletteIndex = draft?.paletteIndex ?: WidgetStyle.palettes.indexOfFirst {
            it.backgroundStart == style.backgroundStart && it.backgroundEnd == style.backgroundEnd
        }.coerceAtLeast(0)
        selectedWidgetContentMode = draft?.contentMode ?: when {
            !style.showLater -> 0
            style.laterCount == 1 -> 1
            else -> 2
        }
        val card = card()
        card.addView(label("Цветовая тема виджета", 13f))
        palettePicker = selectionPicker(WidgetStyle.paletteNames, selectedPaletteIndex) {
            selectedPaletteIndex = it
        }
        card.addView(palettePicker)
        card.addView(actionButton("Оформление отдельного виджета") {
            configureWidgetInstance()
        })
        val scaleProgress = draft?.scaleProgress ?: ((style.textScale * 100).toInt() - 80).coerceIn(0, 60)
        scaleLabel = label("Размер текста: ${scaleProgress + 80}%", 13f, topDp = 12)
        card.addView(scaleLabel)
        scale = SeekBar(this).apply {
            max = 60
            progress = scaleProgress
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
        card.addView(scale)
        card.addView(label("Содержимое виджета", 13f, topDp = 12))
        widgetContentPicker = selectionPicker(
            listOf("Только ближайший урок", "Урок + 1 следующий", "Урок + 2 следующих"),
            selectedWidgetContentMode,
        ) { selectedWidgetContentMode = it }
        card.addView(widgetContentPicker)
        hideFutureCountdown = checkbox(
            "Скрывать таймер, если урок не сегодня",
            draft?.hideCountdown ?: style.hideCountdownWhenNotToday,
        )
        card.addView(hideFutureCountdown)
        root.addView(card)
        root.addView(actionButton("Сохранить настройки виджетов") { saveWidgets() })
    }

    private fun renderSchedule(root: LinearLayout) {
        val card = card()
        card.addView(label("Учебные дни и предметы настраиваются в профилях расписания.", 13f))
        card.addView(navigationTile(
            "◷",
            "Профили звонков и предметов",
            "Учебные дни, время уроков, кабинеты и предметы",
        ) {
            startActivity(Intent(this, ScheduleProfilesActivity::class.java))
        })
        card.addView(label("Учебные каникулы", 14f, bold = true, topDp = 12))
        SchoolCalendar.breaks.forEach { schoolBreak ->
            card.addView(
                label(
                    "${schoolBreak.name}: ${schoolBreak.start.format(calendarDateFormat)}" +
                        " - ${schoolBreak.endInclusive.format(calendarDateFormat)}",
                    13f,
                    topDp = 6,
                ),
            )
        }
        card.addView(label("Хранить прошедшие разовые изменения", 13f, topDp = 12))
        selectedRetentionIndex = (drafts[CATEGORY_SCHEDULE] as? ScheduleDraft)?.retentionIndex
            ?: retentionOptions.indexOf(Store.dailyScheduleRetentionDays(this)).coerceAtLeast(0)
        dailyScheduleRetentionPicker = selectionPicker(
            listOf("До конца дня", "7 дней", "30 дней", "90 дней"),
            selectedRetentionIndex,
        ) { selectedRetentionIndex = it }
        card.addView(dailyScheduleRetentionPicker)
        root.addView(card)
        root.addView(actionButton("Сохранить настройки расписания") {
            Store.saveDailyScheduleRetentionDays(this, retentionOptions[selectedRetentionIndex])
            drafts.remove(CATEGORY_SCHEDULE)
            Toast.makeText(this, "Настройки расписания сохранены", Toast.LENGTH_SHORT).show()
        })
    }

    private fun renderNotifications(root: LinearLayout) {
        val card = card()
        val storedLessonReminderIndex = reminderTimingOptions.indexOf(
            Store.lessonReminderMinutes(this),
        ).coerceAtLeast(0)
        val storedEventReminderIndex = reminderTimingOptions.indexOf(
            Store.eventReminderMinutes(this),
        ).coerceAtLeast(0)
        val draft = drafts[CATEGORY_NOTIFICATIONS] as? NotificationsDraft
        selectedLessonReminderIndex = draft?.lessonReminderIndex ?: storedLessonReminderIndex
        selectedEventReminderIndex = draft?.eventReminderIndex ?: storedEventReminderIndex
        remindersEnabled = checkbox("Напоминания включены", draft?.enabled ?: Store.remindersEnabled(this))
        lessonReminderPicker = selectionPicker(
            reminderTimingLabels,
            selectedLessonReminderIndex,
        ) { selectedLessonReminderIndex = it }
        eventReminderPicker = selectionPicker(
            reminderTimingLabels,
            selectedEventReminderIndex,
        ) { selectedEventReminderIndex = it }
        reminderSound = checkbox("Звук", draft?.sound ?: Store.reminderSoundEnabled(this))
        reminderVibration = checkbox("Вибрация", draft?.vibration ?: Store.reminderVibrationEnabled(this))
        card.addView(remindersEnabled)
        card.addView(label("Перед уроком", 13f, topDp = 8))
        card.addView(lessonReminderPicker)
        card.addView(label("Перед событием", 13f, topDp = 8))
        card.addView(eventReminderPicker)
        card.addView(reminderSound)
        card.addView(reminderVibration)
        root.addView(card)
        root.addView(actionButton("Сохранить уведомления") { saveNotifications() })
    }

    private fun renderData(root: LinearLayout) {
        val card = card()
        card.addView(label("Резервная копия расписания и настроек.", 13f))
        card.addView(actionButton("Экспортировать в файл") { exportBackup() })
        card.addView(actionButton("Импортировать из файла") { importBackup() })
        backupStatus = label("", 13f, topDp = 8)
        card.addView(backupStatus)
        card.addView(actionButton("Отменить последнее изменение") {
            backupStatus.text = if (Store.undoLastChange(this)) {
                "Последнее изменение расписания или события отменено."
            } else {
                "Нет изменений, которые можно отменить."
            }
        })
        root.addView(card)
    }

    private fun renderNetSchool(root: LinearLayout) {
        val account = card()
        val status = try {
            val session = NetSchoolAuthRepository(applicationContext).currentSession()
            when {
                session == null -> "Аккаунт не подключён."
                session.selectedProfileId == null ->
                    "Сессия сохранена, но ученик не выбран. Открой управление аккаунтом."
                else ->
                    "Сессия и выбранный ученик сохранены. Актуальность подключения проверяется на экране аккаунта."
            }
        } catch (error: NetSchoolAuthException) {
            "Не удалось прочитать состояние сессии: ${error.message ?: "ошибка хранилища"}"
        }
        account.addView(label(status, 14f))
        account.addView(navigationTile(
            "◉",
            "Управление аккаунтом",
            "Проверить подключение, выбрать ученика или выйти",
        ) {
            startActivity(Intent(this, NetSchoolActivity::class.java))
        })
        root.addView(account)
    }

    private fun selectionPicker(
        options: List<String>,
        selectedIndex: Int,
        onSelected: (Int) -> Unit,
    ): TextView = LessonlyDialogs.selectionField(this, "Выбери значение", options, selectedIndex, onSelected)

    private fun checkbox(title: String, checked: Boolean) = CheckBox(this).apply {
        text = title
        isChecked = checked
        setTextColor(uiText())
        buttonTintList = ColorStateList.valueOf(uiAccent())
    }

    private fun saveAppearance() {
        val oldAppearance = Store.appAppearance(this)
        val theme = ThemeMode.entries[selectedThemeMode]
        Store.saveAppAppearance(
            this,
            AppAppearance(
                darkMode = theme == ThemeMode.DARK,
                accentIndex = selectedAccentIndex,
                compact = compactMode.isChecked,
                animations = animations.isChecked,
                navigationStyle = NavigationStyle.entries.getOrElse(selectedNavigationStyle) {
                    NavigationStyle.BLURRED_TRANSPARENT
                },
                themeMode = theme,
            ),
        )
        drafts.remove(CATEGORY_APPEARANCE)
        Toast.makeText(this, "Внешний вид сохранён", Toast.LENGTH_SHORT).show()
        if (oldAppearance != Store.appAppearance(this)) recreate()
    }

    private fun saveWidgets() {
        val contentMode = selectedWidgetContentMode
        val palette = WidgetStyle.palettes[selectedPaletteIndex]
        Store.saveWidgetStyle(
            this,
            palette.copy(
                textScale = (scale.progress + 80) / 100f,
                showLater = contentMode > 0,
                laterCount = if (contentMode == 1) 1 else 2,
                hideCountdownWhenNotToday = hideFutureCountdown.isChecked,
            ),
        )
        drafts.remove(CATEGORY_WIDGETS)
        Toast.makeText(this, "Настройки виджетов сохранены", Toast.LENGTH_SHORT).show()
    }

    private fun saveNotifications() {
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
            reminderTimingOptions[selectedLessonReminderIndex],
            reminderTimingOptions[selectedEventReminderIndex],
            reminderSound.isChecked,
            reminderVibration.isChecked,
        )
        requestWidgetRefresh(this)
        drafts.remove(CATEGORY_NOTIFICATIONS)

        Toast.makeText(this, "Настройки уведомлений сохранены", Toast.LENGTH_SHORT).show()
    }

    private fun captureCurrentDraft() {
        when (currentCategory) {
            CATEGORY_APPEARANCE -> drafts[CATEGORY_APPEARANCE] = AppearanceDraft(
                selectedThemeMode,
                selectedAccentIndex,
                compactMode.isChecked,
                animations.isChecked,
                selectedNavigationStyle,
            )
            CATEGORY_WIDGETS -> drafts[CATEGORY_WIDGETS] = WidgetsDraft(
                selectedPaletteIndex,
                scale.progress,
                selectedWidgetContentMode,
                hideFutureCountdown.isChecked,
            )
            CATEGORY_SCHEDULE -> drafts[CATEGORY_SCHEDULE] = ScheduleDraft(selectedRetentionIndex)
            CATEGORY_NOTIFICATIONS -> drafts[CATEGORY_NOTIFICATIONS] = NotificationsDraft(
                remindersEnabled.isChecked,
                selectedLessonReminderIndex,
                selectedEventReminderIndex,
                reminderSound.isChecked,
                reminderVibration.isChecked,
            )
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATION_PERMISSION || !pendingPermissionSave) return
        pendingPermissionSave = false
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            persistComposeReminderSettings()
        } else {
            composeState = composeState.copy(remindersEnabled = false)
            persistComposeReminderSettings()
            Toast.makeText(this, "Разрешение на уведомления не выдано", Toast.LENGTH_LONG).show()
        }
    }

    private fun configureWidgetInstance() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(
            ComponentName(this, LessonWidgetProvider::class.java),
        )
        if (ids.isEmpty()) {
            LessonlyDialogs.message(this, "Виджеты не найдены", "Сначала добавь виджет на главный экран.")
            return
        }
        LessonlyDialogs.selection(
            this,
            "Выбери виджет",
            ids.mapIndexed { index, id -> "Виджет ${index + 1} · ID $id" },
        ) { index ->
            startActivity(
                Intent(this, WidgetConfigActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, ids[index]),
            )
        }
    }

    private fun exportBackup() {
        LessonlyDialogs.selection(
            this,
            "Формат резервной копии",
            listOf(
                "Lessonly (.lessonly) · полный бинарный архив",
                "Совместимый JSON (.json)",
            ),
        ) { choice ->
            if (choice == 0) {
                launchBackupExport(lessonly = true)
            } else {
                LessonlyDialogs.confirm(
                    this,
                    "Экспорт в старый формат",
                    "JSON совместим со старыми версиями Lessonly, но не сохраняет данные " +
                        "изображений фона виджетов и бинарные расширения нового формата.",
                    "Экспортировать JSON",
                ) {
                    launchBackupExport(lessonly = false)
                }
            }
        }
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
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        if (requestCode !in setOf(REQUEST_EXPORT_LESSONLY, REQUEST_EXPORT_JSON, REQUEST_IMPORT)) return
        lifecycleScope.launch {
            try {
                when (requestCode) {
                    REQUEST_EXPORT_LESSONLY, REQUEST_EXPORT_JSON -> {
                        withContext(Dispatchers.IO) {
                            val content = if (requestCode == REQUEST_EXPORT_LESSONLY) {
                                Store.exportLessonly(this@SettingsActivity)
                            } else {
                                Store.exportBackup(this@SettingsActivity).toByteArray(Charsets.UTF_8)
                            }
                            contentResolver.openOutputStream(uri, "wt")?.use {
                                it.write(content)
                            } ?: throw IllegalStateException("Не удалось открыть файл для записи.")
                        }
                        composeState = composeState.copy(
                            backupStatus = if (requestCode == REQUEST_EXPORT_LESSONLY) {
                                "Полная резервная копия .lessonly сохранена."
                            } else {
                                "Совместимая JSON-копия сохранена без изображений фона виджетов."
                            },
                        )
                    }
                    REQUEST_IMPORT -> {
                        val (content, preview) = withContext(Dispatchers.IO) {
                            val bytes = contentResolver.openInputStream(uri)?.use {
                                it.readBounded(LessonlyFileFormat.MAX_FILE_SIZE)
                            } ?: throw IllegalStateException("Не удалось открыть файл.")
                            bytes to Store.previewBackup(bytes).summary()
                        }
                        pendingImportContent = content
                        composeState = composeState.copy(importPreview = preview)
                    }
                }
            } catch (error: Exception) {
                showSettingsError(error)
            }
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

    companion object {
        const val EXTRA_CATEGORY = "ru.lessonwidget.extra.SETTINGS_CATEGORY"
        const val CATEGORY_APPEARANCE = "appearance"
        const val CATEGORY_WIDGETS = "widgets"
        const val CATEGORY_SCHEDULE = "schedule"
        const val CATEGORY_NOTIFICATIONS = "notifications"
        const val CATEGORY_DATA = "data"
        const val CATEGORY_NETSCHOOL = "netschool"

        const val REQUEST_EXPORT_LESSONLY = 4002
        const val REQUEST_IMPORT = 4003
        const val REQUEST_NOTIFICATION_PERMISSION = 4004
        const val REQUEST_EXPORT_JSON = 4005

        private const val STATE_CATEGORY = "settings_category"
        private val reminderTimingLabels = listOf(0, 5, 10, 15, 30, 45, 60).map { minutes ->
            if (minutes == 0) "В момент начала" else "За $minutes мин."
        }
        private val categoryEntries = listOf(
            CategoryEntry(CATEGORY_APPEARANCE, "◉", "Внешний вид", "Тема, акцент, навигация и параметры интерфейса"),
            CategoryEntry(CATEGORY_WIDGETS, "▦", "Виджеты", "Содержимое, масштаб текста и оформление экземпляров"),
            CategoryEntry(CATEGORY_SCHEDULE, "▣", "Расписание", "Учебные дни, каникулы, звонки и хранение изменений"),
            CategoryEntry(CATEGORY_NOTIFICATIONS, "♧", "Уведомления", "Напоминания об уроках и событиях"),
            CategoryEntry(CATEGORY_DATA, "▤", "Данные и резервные копии", "Экспорт, импорт и отмена последнего изменения"),
            CategoryEntry(CATEGORY_NETSCHOOL, "◎", "Аккаунт NetSchool", "Подключение, ученик, сессия и выход"),
        )
        private val categoryKeys = categoryEntries.mapTo(mutableSetOf()) { it.key }
    }

    private sealed interface SettingsDraft

    private data class AppearanceDraft(
        val themeMode: Int,
        val accentIndex: Int,
        val compact: Boolean,
        val animations: Boolean,
        val navigationStyle: Int,
    ) : SettingsDraft

    private data class WidgetsDraft(
        val paletteIndex: Int,
        val scaleProgress: Int,
        val contentMode: Int,
        val hideCountdown: Boolean,
    ) : SettingsDraft

    private data class ScheduleDraft(val retentionIndex: Int) : SettingsDraft

    private data class NotificationsDraft(
        val enabled: Boolean,
        val lessonReminderIndex: Int,
        val eventReminderIndex: Int,
        val sound: Boolean,
        val vibration: Boolean,
    ) : SettingsDraft

    private data class CategoryEntry(
        val key: String,
        val icon: String,
        val title: String,
        val subtitle: String,
    )
}
