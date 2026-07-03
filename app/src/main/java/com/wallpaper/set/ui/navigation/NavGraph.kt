package com.hilamalu.oshiwall.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.hilamalu.oshiwall.ui.schedule.TriggerTypeDialog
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

    // 壁紙一覧での複数選択（長押しで開始）。ボトムナビは別コンポーザブルの
    // WallpaperListScreen をまたいで参照する必要があるため、ここに持ち上げる。
    // rememberSaveableにして、回転やプロセス再生成をまたいでも選択状態を保つ。
    var selectedWallpaperIds by rememberSaveable { mutableStateOf<Set<Long>>(emptySet()) }

    // 複数選択中に「切替タイミング」タブを押したときのトリガー種別選択ダイアログ。
    // 選んだ種別と、そのとき選択されていた壁紙IDをスケジュール追加画面に引き継ぐ。
    var showScheduleTriggerDialog by rememberSaveable { mutableStateOf(false) }
    var pendingScheduleWallpaperIds by rememberSaveable { mutableStateOf<Set<Long>>(emptySet()) }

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
                                // 壁紙を複数選択したまま「切替タイミング」を押した場合は、
                                // 一覧へ遷移する代わりにトリガー種別ダイアログを出す。
                                if (item.route == Screen.ScheduleList.route &&
                                    currentDestination?.route == Screen.WallpaperList.route &&
                                    selectedWallpaperIds.isNotEmpty()
                                ) {
                                    showScheduleTriggerDialog = true
                                } else {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            }
                        )
                    }
                }
            }
        },
        // ステータスバー等の inset は各画面が自前の Scaffold/TopAppBar で処理する。
        // ここで確保すると TopAppBar 内部の inset 処理と二重になり、
        // ヘッダー上部にステータスバー分の無駄な余白が生まれる。
        contentWindowInsets = WindowInsets(0)
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.WallpaperList.route,
            // ボトムナビ分として適用した padding は consumed として伝搬し、
            // 内側の Scaffold が同じ inset を再度確保しないようにする。
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            composable(Screen.WallpaperList.route) {
                // 追加は一覧の FAB から Photo Picker（複数選択）で直接取り込む。
                // この画面への遷移は既存壁紙の編集のみ。
                WallpaperListScreen(
                    onEditWallpaper = { id ->
                        navController.navigate(Screen.WallpaperEdit.createRoute(id))
                    },
                    selectedIds = selectedWallpaperIds,
                    onSelectedIdsChange = { selectedWallpaperIds = it },
                    onAddScheduleFromSelection = { showScheduleTriggerDialog = true }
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
                        // 壁紙一覧の複数選択からの引き継ぎではない通常の追加なので、
                        // 前回分が残っていないようクリアしておく。
                        pendingScheduleWallpaperIds = emptySet()
                        navController.navigate(
                            Screen.ScheduleEdit.createRoute(triggerType = triggerType)
                        )
                    },
                    onEditSchedule = { id ->
                        // 既存スケジュールの編集なので、壁紙一覧からの引き継ぎ分が
                        // 残っていれば誤って適用されないようクリアしておく。
                        pendingScheduleWallpaperIds = emptySet()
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
                    initialSelectedWallpaperIds = pendingScheduleWallpaperIds,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }

    // 壁紙一覧で複数選択中に「切替タイミング」を押したときのトリガー種別選択。
    // 選んだら選択状態を引き継いだままスケジュール追加画面へ直接遷移する。
    if (showScheduleTriggerDialog) {
        TriggerTypeDialog(
            onDismiss = { showScheduleTriggerDialog = false },
            onSelect = { triggerType ->
                showScheduleTriggerDialog = false
                pendingScheduleWallpaperIds = selectedWallpaperIds
                selectedWallpaperIds = emptySet()
                navController.navigate(
                    Screen.ScheduleEdit.createRoute(triggerType = triggerType)
                )
            }
        )
    }
}
