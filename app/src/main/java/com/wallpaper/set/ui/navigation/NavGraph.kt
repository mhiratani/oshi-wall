package com.hilamalu.oshiwall.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hilamalu.oshiwall.R
import com.hilamalu.oshiwall.ui.schedule.ScheduleEditScreen
import com.hilamalu.oshiwall.ui.schedule.ScheduleListScreen
import com.hilamalu.oshiwall.ui.wallpaper.WallpaperEditScreen
import com.hilamalu.oshiwall.ui.wallpaper.WallpaperListScreen

sealed class Screen(val route: String) {
    data object WallpaperList : Screen("wallpaper_list")
    data object WallpaperEdit : Screen("wallpaper_edit/{wallpaperId}") {
        fun createRoute(wallpaperId: Long = 0) = "wallpaper_edit/$wallpaperId"
    }
    data object ScheduleList : Screen("schedule_list")
    data object ScheduleEdit : Screen("schedule_edit/{scheduleId}/{triggerType}") {
        // triggerType is only used when adding (scheduleId == 0); editing loads
        // the persisted type from the DB.
        fun createRoute(scheduleId: Long = 0, triggerType: Int = 0) =
            "schedule_edit/$scheduleId/$triggerType"
    }
}

data class BottomNavItem(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val route: String
)

val bottomNavItems = listOf(
    BottomNavItem(R.string.nav_wallpaper, Icons.Default.Wallpaper, Screen.WallpaperList.route),
    BottomNavItem(R.string.nav_schedule, Icons.Default.Schedule, Screen.ScheduleList.route)
)

@Composable
fun SetWallpaperNavGraph() {
    val navController = rememberNavController()

    Scaffold(
        bottomBar = {
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry?.destination

            // Only show bottom bar on list screens
            val showBottomBar = currentDestination?.route in listOf(
                Screen.WallpaperList.route,
                Screen.ScheduleList.route
            )

                if (showBottomBar) {
                NavigationBar {
                    bottomNavItems.forEach { item ->
                        val label = stringResource(item.labelRes)
                        NavigationBarItem(
                            icon = { Icon(item.icon, contentDescription = label) },
                            label = { Text(label) },
                            selected = currentDestination?.hierarchy?.any { it.route == item.route } == true,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.WallpaperList.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.WallpaperList.route) {
                WallpaperListScreen(
                    onAddWallpaper = {
                        navController.navigate(Screen.WallpaperEdit.createRoute())
                    },
                    onEditWallpaper = { id ->
                        navController.navigate(Screen.WallpaperEdit.createRoute(id))
                    }
                )
            }

            composable(
                route = Screen.WallpaperEdit.route,
                arguments = listOf(navArgument("wallpaperId") {
                    type = NavType.LongType
                    defaultValue = 0L
                })
            ) { backStackEntry ->
                val wallpaperId = backStackEntry.arguments?.getLong("wallpaperId") ?: 0L
                WallpaperEditScreen(
                    wallpaperId = wallpaperId,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(Screen.ScheduleList.route) {
                ScheduleListScreen(
                    onAddSchedule = { triggerType ->
                        navController.navigate(
                            Screen.ScheduleEdit.createRoute(triggerType = triggerType)
                        )
                    },
                    onEditSchedule = { id ->
                        navController.navigate(Screen.ScheduleEdit.createRoute(id))
                    }
                )
            }

            composable(
                route = Screen.ScheduleEdit.route,
                arguments = listOf(
                    navArgument("scheduleId") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument("triggerType") {
                        type = NavType.IntType
                        defaultValue = 0
                    }
                )
            ) { backStackEntry ->
                val scheduleId = backStackEntry.arguments?.getLong("scheduleId") ?: 0L
                val triggerType = backStackEntry.arguments?.getInt("triggerType") ?: 0
                ScheduleEditScreen(
                    scheduleId = scheduleId,
                    initialTriggerType = triggerType,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
