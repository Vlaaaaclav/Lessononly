package ru.lessonwidget.ui.navigation

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Alignment
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lessonwidget.ClassPickerViewModel
import ru.lessonwidget.DayScheduleViewModel
import ru.lessonwidget.DailyScheduleViewModel
import ru.lessonwidget.EventsViewModel
import ru.lessonwidget.MainSection
import ru.lessonwidget.NetSchoolAccountViewModel
import ru.lessonwidget.NetSchoolLoginActivity
import ru.lessonwidget.NotificationsViewModel
import ru.lessonwidget.ScheduleCopyViewModel
import ru.lessonwidget.ScheduleEditViewModel
import ru.lessonwidget.ScheduleOcr
import ru.lessonwidget.ScheduleProfilesViewModel
import ru.lessonwidget.SettingsViewModel
import ru.lessonwidget.Store
import ru.lessonwidget.WidgetConfigActivity
import ru.lessonwidget.WidgetCatalogViewModel
import ru.lessonwidget.WidgetRegistry
import ru.lessonwidget.ScheduleCopyScreen
import ru.lessonwidget.ScheduleEditScreen
import ru.lessonwidget.ScheduleProfilesScreen
import ru.lessonwidget.DailyScheduleScreen
import ru.lessonwidget.DayScheduleScreen
import ru.lessonwidget.ui.ClassPickerScreen
import ru.lessonwidget.ui.DiaryRoute
import ru.lessonwidget.ui.HomeScreen
import ru.lessonwidget.ui.MoreScreen
import ru.lessonwidget.ui.ScheduleScreen
import ru.lessonwidget.ui.SettingsScreen
import ru.lessonwidget.ui.NetSchoolAccountRoute as NetSchoolAccountRouteScreen
import ru.lessonwidget.ui.EventsScreen
import ru.lessonwidget.ui.NotificationsScreen
import ru.lessonwidget.ui.WidgetCatalogScreen
import java.io.IOException
import java.time.LocalDate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.lessonwidget.update.UpdateCheckState
import ru.lessonwidget.update.UpdateViewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun LessonlyNavigation(
    navController: NavHostController,
    startGraph: String,
    updateViewModel: UpdateViewModel,
) {
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val hazeState = rememberHazeState()
    Scaffold(
        bottomBar = {
            Column {
                LessonlyBottomNavigation(navController, hazeState)
                UpdateActionBar(
                    state = updateState,
                    onDownload = updateViewModel::download,
                    onInstall = updateViewModel::install,
                )
            }
        },
    ) { contentPadding ->
        NavHost(
            navController = navController,
            startDestination = startGraph,
            modifier = Modifier
                .padding(contentPadding)
                .hazeSource(hazeState),
        ) {
            navigation(
                startDestination = LessonlyRoutes.HOME,
                route = LessonlyRoutes.HOME_GRAPH,
            ) {
                composable(LessonlyRoutes.HOME) {
                    HomeScreen(
                        onOpenSchedule = { navController.navigateToSection(MainSection.SCHEDULE) },
                        onOpenClassPicker = { navController.navigate(LessonlyRoutes.CLASS_PICKER) },
                        onOpenNotifications = { navController.open(LessonlyRoutes.NOTIFICATIONS) },
                    )
                }
            }

            navigation(
                startDestination = LessonlyRoutes.SCHEDULE,
                route = LessonlyRoutes.SCHEDULE_GRAPH,
            ) {
                composable(LessonlyRoutes.SCHEDULE) {
                    ScheduleScreen(
                        onOpenClassPicker = { navController.navigate(LessonlyRoutes.CLASS_PICKER) },
                        onOpenProfileBellEditor = {
                            navController.open(LessonlyRoutes.SCHEDULE_PROFILES)
                        },
                        onOpenWeeklyEditor = { classId ->
                            navController.open(LessonlyRoutes.scheduleEdit(classId))
                        },
                        onCopyWeeklySchedule = {
                            navController.open(LessonlyRoutes.SCHEDULE_COPY)
                        },
                        onOpenDailyOverrides = { classId, _ ->
                            navController.open(LessonlyRoutes.dailySchedule(classId))
                        },
                        onOpenDayDetail = { classId, date ->
                            navController.open(LessonlyRoutes.daySchedule(date.toString(), classId))
                        },
                    )
                }
                composable(LessonlyRoutes.CLASS_PICKER) {
                    val viewModel: ClassPickerViewModel = viewModel()
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(state.selectionComplete) {
                        if (state.selectionComplete) navController.popBackStack()
                    }
                    ClassPickerScreen(
                        state = state,
                        onSelectClass = viewModel::selectClass,
                        onDismissError = viewModel::dismissError,
                        onBack = { navController.popBackStack() },
                        onSectionSelected = navController::navigateToSection,
                        showBottomNavigation = false,
                    )
                }
                composable(LessonlyRoutes.SCHEDULE_PROFILES) {
                    val viewModel: ScheduleProfilesViewModel = viewModel()
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { viewModel.load() }
                    ScheduleProfilesScreen(
                        state = state,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    route = LessonlyRoutes.SCHEDULE_EDIT,
                    arguments = listOf(navArgument(LessonlyRoutes.ARG_CLASS_ID) {
                        type = NavType.StringType
                    }),
                ) { entry ->
                    val viewModel: ScheduleEditViewModel = viewModel()
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val classId = requireNotNull(
                        entry.arguments?.getString(LessonlyRoutes.ARG_CLASS_ID),
                    )
                    LaunchedEffect(classId) { viewModel.load(classId) }
                    val context = LocalContext.current
                    val scope = rememberCoroutineScope()
                    val filePicker = rememberLauncherForActivityResult(
                        ActivityResultContracts.GetContent(),
                    ) { uri: Uri? ->
                        if (uri != null) {
                            scope.launch {
                                try {
                                    val contents = withContext(Dispatchers.IO) {
                                        context.contentResolver.openInputStream(uri)
                                            ?.bufferedReader(Charsets.UTF_8)
                                            ?.use { it.readText() }
                                            ?: throw IOException("Не удалось открыть выбранный файл.")
                                    }
                                    viewModel.loadText(contents.removePrefix("\uFEFF"))
                                } catch (error: IOException) {
                                    viewModel.setError(error.message ?: "Не удалось прочитать файл.")
                                } catch (error: SecurityException) {
                                    viewModel.setError("Нет доступа к выбранному файлу.")
                                }
                            }
                        }
                    }
                    val imagePicker = rememberLauncherForActivityResult(
                        ActivityResultContracts.GetContent(),
                    ) { uri: Uri? ->
                        if (uri != null) {
                            scope.launch {
                                try {
                                    val text = withContext(Dispatchers.IO) {
                                        ScheduleOcr.recognize(context, uri)
                                    }
                                    viewModel.loadText(text)
                                } catch (error: Exception) {
                                    viewModel.setError(error.message ?: "Не удалось распознать фото.")
                                }
                            }
                        }
                    }
                    ScheduleEditScreen(
                        state = state,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onPickFile = { filePicker.launch("text/*") },
                        onPickImage = { imagePicker.launch("image/*") },
                    )
                }
                composable(LessonlyRoutes.SCHEDULE_COPY) {
                    val viewModel: ScheduleCopyViewModel = viewModel()
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val context = LocalContext.current
                    LaunchedEffect(Unit) { viewModel.load() }
                    LaunchedEffect(state.copied) {
                        if (state.copied) {
                            val targetName = state.classes.getOrNull(state.target)?.name.orEmpty()
                            Toast.makeText(
                                context,
                                "Расписание скопировано в $targetName.",
                                Toast.LENGTH_SHORT,
                            ).show()
                            navController.popBackStack()
                        }
                    }
                    ScheduleCopyScreen(
                        state = state,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    route = LessonlyRoutes.DAILY_SCHEDULE,
                    arguments = listOf(navArgument(LessonlyRoutes.ARG_CLASS_ID) {
                        type = NavType.StringType
                    }),
                ) { entry ->
                    val viewModel: DailyScheduleViewModel = viewModel()
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val classId = requireNotNull(
                        entry.arguments?.getString(LessonlyRoutes.ARG_CLASS_ID),
                    )
                    LaunchedEffect(classId) { viewModel.load(classId) }
                    DailyScheduleScreen(
                        state = state,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenDay = { date ->
                            navController.open(LessonlyRoutes.daySchedule(date.toString(), classId))
                        },
                    )
                }
                composable(
                    route = LessonlyRoutes.DAY_SCHEDULE,
                    arguments = listOf(
                        navArgument(LessonlyRoutes.ARG_DATE) { type = NavType.StringType },
                        navArgument(LessonlyRoutes.ARG_CLASS_ID) { type = NavType.StringType },
                    ),
                ) { entry ->
                    val viewModel: DayScheduleViewModel = viewModel()
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val classId = requireNotNull(
                        entry.arguments?.getString(LessonlyRoutes.ARG_CLASS_ID),
                    )
                    val date = LocalDate.parse(
                        requireNotNull(entry.arguments?.getString(LessonlyRoutes.ARG_DATE)),
                    )
                    LaunchedEffect(classId, date) { viewModel.load(classId, date) }
                    DayScheduleScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onDateChange = viewModel::selectDate,
                        onEditDaily = {
                            navController.open(LessonlyRoutes.dailySchedule(classId))
                        },
                    )
                }
            }

            navigation(
                startDestination = LessonlyRoutes.DIARY,
                route = LessonlyRoutes.DIARY_GRAPH,
            ) {
                composable(LessonlyRoutes.DIARY) {
                    DiaryRoute(
                        onOpenNetSchoolAccount = {
                            navController.open(LessonlyRoutes.NETSCHOOL)
                        },
                    )
                }
            }

            navigation(
                startDestination = LessonlyRoutes.MORE,
                route = LessonlyRoutes.MORE_GRAPH,
            ) {
                composable(LessonlyRoutes.MORE) {
                    val context = LocalContext.current
                    MoreScreen(
                        onOpenSettings = { navController.open(LessonlyRoutes.settings()) },
                        onOpenWidgetCatalog = {
                            navController.open(LessonlyRoutes.WIDGET_CATALOG)
                        },
                        onOpenScheduleChanges = {
                            navController.open(
                                LessonlyRoutes.dailySchedule(Store.selectedClassId(context)),
                            )
                        },
                        onOpenEvents = { navController.open(LessonlyRoutes.EVENTS) },
                    )
                }
                composable(LessonlyRoutes.WIDGET_CATALOG) {
                    val viewModel: WidgetCatalogViewModel = viewModel()
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val context = LocalContext.current
                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) viewModel.load()
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    WidgetCatalogScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onAddWidget = { type ->
                            val manager = AppWidgetManager.getInstance(context)
                            if (!manager.isRequestPinAppWidgetSupported) {
                                Toast.makeText(
                                    context,
                                    "Лаунчер не поддерживает прямое добавление виджетов. Добавь его через системный список.",
                                    Toast.LENGTH_LONG,
                                ).show()
                            } else if (!manager.requestPinAppWidget(
                                    WidgetRegistry.providerComponent(context, type),
                                    null,
                                    null,
                                )
                            ) {
                                Toast.makeText(
                                    context,
                                    "Не удалось запросить добавление виджета.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        onConfigureWidget = { appWidgetId ->
                            context.startActivity(
                                Intent(context, WidgetConfigActivity::class.java)
                                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                            )
                        },
                    )
                }
                composable(
                    route = LessonlyRoutes.SETTINGS,
                    arguments = listOf(navArgument(LessonlyRoutes.ARG_CATEGORY) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { entry ->
                    SettingsRoute(
                        category = entry.arguments?.getString(LessonlyRoutes.ARG_CATEGORY),
                        navController = navController,
                        updateViewModel = updateViewModel,
                    )
                }
                composable(LessonlyRoutes.EVENTS) {
                    EventsRoute(onBack = { navController.popBackStack() })
                }
                composable(LessonlyRoutes.NOTIFICATIONS) {
                    NotificationsRoute(onBack = { navController.popBackStack() })
                }
                composable(LessonlyRoutes.NETSCHOOL) {
                    NetSchoolAccountRoute(
                        onBack = { navController.popBackStack() },
                        onOpenDiary = { navController.navigateToSection(MainSection.DIARY) },
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateActionBar(
    state: ru.lessonwidget.update.UpdateUiState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
) {
    if (state.checkState !is UpdateCheckState.Available) return

    val downloading = state.downloadState.downloading
    val downloaded = state.checkedApk != null
    val buttonText = when {
        downloaded -> "Обновить."
        downloading -> "Загружаем обновление…"
        state.downloadState.error != null -> "Повторить загрузку"
        else -> "Найдено новое обновление! Установить?"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (downloading) {
            LinearProgressIndicator(
                progress = { state.downloadState.percent / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "${state.downloadState.percent}% · ${state.downloadState.downloadedBytes / 1024} КБ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.downloadState.error?.let { error ->
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = if (downloaded) onInstall else onDownload,
            enabled = !downloading,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
        ) {
            Text(
                text = buttonText,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

@Composable
private fun EventsRoute(onBack: () -> Unit) {
    val viewModel: EventsViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    EventsScreen(
        state = state,
        onBack = onBack,
        onTitleChange = viewModel::setTitle,
        onDateClick = viewModel::showDatePicker,
        onStartClick = viewModel::showStartPicker,
        onEndClick = viewModel::showEndPicker,
        onRepeatUntilClick = viewModel::showRepeatUntilPicker,
        onFrequencyChange = viewModel::setFrequency,
        onWeekdayToggle = viewModel::toggleWeekday,
        onExcludedDatesChange = viewModel::setExcludedDates,
        onToggleEditor = viewModel::toggleEditor,
        onSave = viewModel::saveEvent,
        onDismissMessage = viewModel::dismissMessage,
        onEdit = viewModel::editEvent,
        onDelete = viewModel::deleteEvent,
        onConfirmDelete = viewModel::confirmDelete,
        onCancelDelete = viewModel::cancelDelete,
        onConfirmConflict = viewModel::confirmConflictSave,
        onCancelConflict = viewModel::cancelConflictSave,
        onDateSelected = viewModel::setDate,
        onTimeSelected = viewModel::setTime,
        onDismissPicker = viewModel::dismissPicker,
    )
}

@Composable
private fun NotificationsRoute(onBack: () -> Unit) {
    val viewModel: NotificationsViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    NotificationsScreen(
        state = state,
        onBack = onBack,
        onClearClick = viewModel::requestClear,
        onConfirmClear = viewModel::confirmClear,
        onCancelClear = viewModel::cancelClear,
        onResetCorruptHistory = viewModel::resetCorruptHistory,
    )
}

@Composable
private fun SettingsRoute(
    category: String?,
    navController: NavHostController,
    updateViewModel: UpdateViewModel,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val viewModel: SettingsViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(category) { viewModel.setCategory(category) }

    val lessonlyExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> uri?.let(viewModel::exportBackup) }
    val backupImport = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::previewBackup) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> viewModel.saveNotifications(permissionGranted = granted) }

    SettingsScreen(
        state = state.copy(
            updateCheckState = updateState.checkState,
            updateDownloadState = updateState.downloadState,
            updateAutoCheck = updateState.autoCheckEnabled,
            updateLastCheck = updateState.lastCheckTime,
            updateCheckedApkReady = updateState.checkedApk != null,
        ),
        onStateChange = viewModel::updateState,
        onBack = { navController.popBackStack() },
        onOpenProfiles = { navController.open(LessonlyRoutes.SCHEDULE_PROFILES) },
        onManageAccount = { navController.open(LessonlyRoutes.NETSCHOOL) },
        onSaveAppearance = { viewModel.saveAppearance { changed -> if (changed) activity?.recreate() } },
        onSaveWidgets = viewModel::saveWidgets,
        onOpenWidgetPicker = {
            viewModel.setWidgetPicker(
                WidgetRegistry.installedWidgets(context).map { it.first },
            )
        },
        onChooseWidget = { appWidgetId ->
            viewModel.closeWidgetPicker()
            context.startActivity(
                Intent(context, WidgetConfigActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
            )
        },
        onSaveSchedule = viewModel::saveSchedule,
        onSaveNotifications = {
            val permissionMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                state.remindersEnabled &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            if (permissionMissing) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                viewModel.saveNotifications()
            }
        },
        onExport = { lessonlyExport.launch("lessonly-backup.lessonly") },
        onImport = {
            backupImport.launch(
                arrayOf(
                    "application/vnd.lessonly.backup",
                    "application/octet-stream",
                    "application/json",
                ),
            )
        },
        onUndo = viewModel::undoLastChange,
        onConfirmImport = viewModel::confirmImport,
        onDismissImport = viewModel::dismissImport,
        onSectionSelected = navController::navigateToSection,
        onUpdateCheck = { updateViewModel.check(force = true) },
        onUpdateDownload = updateViewModel::download,
        onUpdateCancel = updateViewModel::cancelDownload,
        onUpdateInstall = updateViewModel::install,
        onUpdateAutoCheckChange = updateViewModel::setAutoCheckEnabled,
        showBottomNavigation = false,
    )
}

@Composable
private fun NetSchoolAccountRoute(
    onBack: () -> Unit,
    onOpenDiary: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: NetSchoolAccountViewModel = viewModel()
    val loginLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val deviceCode = result.data?.getIntExtra(
                ru.lessonwidget.EXTRA_NETSCHOOL_DEVICE_CODE,
                0,
            ) ?: 0
            if (deviceCode > 0) viewModel.completeLogin(deviceCode)
            else viewModel.showLoginError("Не удалось получить подтверждение от портала.")
        } else {
            viewModel.onLoginCancelled()
        }
    }
    NetSchoolAccountRouteScreen(
        onBack = onBack,
        onStartLogin = {
            loginLauncher.launch(Intent(context, NetSchoolLoginActivity::class.java))
        },
        onOpenDiary = onOpenDiary,
        viewModel = viewModel,
    )
}

private fun NavHostController.open(route: String) {
    navigate(route) { launchSingleTop = true }
}

fun NavHostController.navigateToSection(section: MainSection) {
    navigate(LessonlyRoutes.graph(section)) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
