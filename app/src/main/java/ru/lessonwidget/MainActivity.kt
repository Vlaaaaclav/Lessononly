package ru.lessonwidget

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.activity.viewModels
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import ru.lessonwidget.ui.LessonlyMaterialTheme
import ru.lessonwidget.ui.lessonlyPalette
import ru.lessonwidget.ui.navigation.LessonlyNavigation
import ru.lessonwidget.ui.navigation.LessonlyRoutes
import ru.lessonwidget.ui.navigation.navigateToSection
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import ru.lessonwidget.update.UpdateViewModel
import ru.lessonwidget.update.UpdateWorker

class MainActivity : ThemedActivity() {
    private val navigationIntents = Channel<Intent>(Channel.UNLIMITED)
    private val updateViewModel: UpdateViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launchIntent = intent
        val initialSection = sectionFrom(launchIntent)
        if (savedInstanceState == null) {
            launchIntent.getStringExtra(EXTRA_CLASS_ID)?.let { Store.selectClass(this, it) }
        }
        scheduleUpdateCheck()

        setContent {
            LessonlyMaterialTheme(lessonlyPalette()) {
                val navController = rememberNavController()
                LaunchedEffect(Unit) {
                    if (AppSettings.boolean(this@MainActivity, "update_auto_check", true) &&
                        shouldCheckOnStartup()
                    ) {
                        updateViewModel.check(force = false)
                    }
                }
                LaunchedEffect(navController) {
                    if (savedInstanceState == null) {
                        processIntent(navController, launchIntent, initialLaunch = true)
                    }
                    navigationIntents.receiveAsFlow().collect { newIntent ->
                        processIntent(navController, newIntent, initialLaunch = false)
                    }
                }
                LessonlyNavigation(
                    navController = navController,
                    startGraph = LessonlyRoutes.graph(initialSection),
                    updateViewModel = updateViewModel,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_CLASS_ID)?.let { Store.selectClass(this, it) }
        navigationIntents.trySend(intent)
    }

    override fun onResume() {
        super.onResume()
        updateViewModel.refreshInstalledVersion()
    }

    private fun scheduleUpdateCheck() {
        if (!AppSettings.boolean(this, "update_auto_check", true)) return
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "lessonly_update_check",
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private fun shouldCheckOnStartup(): Boolean {
        val last = AppSettings.string(this, "update_last_check", "")
        val lastMillis = try {
            java.time.Instant.parse(last).toEpochMilli()
        } catch (_: Exception) {
            0L
        }
        return System.currentTimeMillis() - lastMillis >= 6 * 60 * 60 * 1000
    }

    override fun onDestroy() {
        navigationIntents.close()
        super.onDestroy()
    }

    private fun processIntent(
        navController: NavHostController,
        intent: Intent,
        initialLaunch: Boolean,
    ) {
        val section = sectionFrom(intent)
        val destination = intent.getStringExtra(EXTRA_DESTINATION)
        val openDay = destination == DESTINATION_DAY_SCHEDULE

        if (!initialLaunch || openDay) {
            navController.navigateToSection(section)
        }
        if (openDay) {
            val date = intent.getStringExtra(EXTRA_DATE)?.let(LocalDate::parse) ?: LocalDate.now()
            val classId = intent.getStringExtra(EXTRA_CLASS_ID) ?: Store.selectedClassId(this)
            navController.navigate(LessonlyRoutes.daySchedule(date.toString(), classId)) {
                launchSingleTop = true
            }
        }
    }

    private fun sectionFrom(intent: Intent): MainSection =
        MainSection.entries.getOrElse(
            intent.getIntExtra(EXTRA_SECTION, MainSection.HOME.ordinal),
        ) { MainSection.HOME }

    companion object {
        const val EXTRA_SECTION = "ru.lessonwidget.extra.MAIN_SECTION"
        const val EXTRA_CLASS_ID = "ru.lessonwidget.extra.MAIN_CLASS_ID"
        const val EXTRA_DESTINATION = "ru.lessonwidget.extra.MAIN_DESTINATION"
        const val EXTRA_DATE = "ru.lessonwidget.extra.MAIN_DATE"
        const val DESTINATION_DAY_SCHEDULE = "day_schedule"
    }
}
