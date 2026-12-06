package ru.lessonwidget.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.HazeDefaults
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.NavDestination.Companion.hierarchy
import ru.lessonwidget.MainSection

private data class MainTab(
    val section: MainSection,
    val graphRoute: String,
)

private val mainTabs = listOf(
    MainTab(MainSection.HOME, LessonlyRoutes.HOME_GRAPH),
    MainTab(MainSection.SCHEDULE, LessonlyRoutes.SCHEDULE_GRAPH),
    MainTab(MainSection.DIARY, LessonlyRoutes.DIARY_GRAPH),
    MainTab(MainSection.MORE, LessonlyRoutes.MORE_GRAPH),
)

@Composable
fun LessonlyBottomNavigation(navController: NavHostController, hazeState: HazeState) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
    ) {
        Surface(
            modifier = Modifier.hazeEffect(
                state = hazeState,
                style = HazeStyle(
                    backgroundColor = Color.Transparent,
                    tint = HazeDefaults.tint(MaterialTheme.colorScheme.surface.copy(alpha = 0.58f)),
                    blurRadius = 18.dp,
                    noiseFactor = 0f,
                ),
            ),
            shape = RoundedCornerShape(22.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)),
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
        ) {
            NavigationBar(
                modifier = Modifier.height(64.dp),
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
            ) {
                mainTabs.forEach { tab ->
                    val selected = currentDestination
                        ?.hierarchy
                        ?.any { it.route == tab.graphRoute } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.graphRoute) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                painter = painterResource(tab.section.iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        label = {
                            Text(
                                text = tab.section.title,
                                style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp),
                            )
                        },
                        alwaysShowLabel = true,
                    )
                }
            }
        }
    }
}
