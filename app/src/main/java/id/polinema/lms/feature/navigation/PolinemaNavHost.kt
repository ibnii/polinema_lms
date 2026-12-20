package id.polinema.lms.feature.navigation

import android.content.Context
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import id.polinema.lms.core.ui.components.LocalNavAnimatedVisibilityScope
import id.polinema.lms.core.ui.components.LocalSharedTransitionScope
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaMotion
import android.net.Uri
import id.polinema.lms.core.viewer.ViewerTarget
import id.polinema.lms.feature.viewer.FileViewerScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import id.polinema.lms.AppContainer
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.notification.NewTaskWorker
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.feature.assignment.AssignmentDetailScreen
import id.polinema.lms.feature.assignment.AssignmentViewModel
import id.polinema.lms.feature.auth.LoginScreen
import id.polinema.lms.feature.auth.LoginViewModel
import id.polinema.lms.feature.chat.ChatListScreen
import id.polinema.lms.feature.chat.ChatThreadScreen
import id.polinema.lms.feature.chat.ChatViewModel
import id.polinema.lms.feature.courses.CourseDetailScreen
import id.polinema.lms.feature.courses.CoursesScreen
import id.polinema.lms.feature.courses.CoursesViewModel
import id.polinema.lms.feature.dashboard.DashboardScreen
import id.polinema.lms.feature.dashboard.DashboardViewModel
import id.polinema.lms.feature.grades.GradesScreen
import id.polinema.lms.feature.grades.GradesViewModel
import id.polinema.lms.feature.more.MoreMenuScreen
import id.polinema.lms.feature.settings.SettingsScreen
import id.polinema.lms.feature.settings.SettingsViewModel
import id.polinema.lms.feature.tasks.TaskFilterTab
import id.polinema.lms.feature.tasks.TasksScreen
import id.polinema.lms.feature.tasks.TasksViewModel

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val BOTTOM_TABS = listOf(
    BottomNavTab("dashboard", "Beranda", Icons.Outlined.Home, Icons.Filled.Home),
    BottomNavTab("tasks", "Tugas", Icons.Outlined.AssignmentTurnedIn, Icons.Filled.AssignmentTurnedIn),
    BottomNavTab("courses", "Matkul", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
    BottomNavTab("more", "Lainnya", Icons.Outlined.MoreHoriz, Icons.Filled.MoreHoriz),
)

/** Setiap tujuan navigasi menyediakan AnimatedVisibilityScope-nya untuk shared element. */
private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(route = route, arguments = arguments) { entry ->
    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
        content(entry)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PolinemaNavHost(
    container: AppContainer,
    appContext: Context,
    deepLinkAssignCmid: String?,
    onDeepLinkConsumed: () -> Unit,
    onThemeChanged: (ThemeMode) -> Unit,
) {
    val navController = rememberNavController()
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()
    val reducedMotion = LocalReducedMotion.current
    var sessionGeneration by remember { mutableIntStateOf(0) }
    val isLoggedIn = remember(sessionGeneration) { container.sessionStore.load() != null }
    val startDestination = remember { if (isLoggedIn) "dashboard" else "login" }

    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    val showBottomBar = currentRoute in setOf("dashboard", "tasks", "courses", "more")

    val dashboardVm = remember(sessionGeneration) { DashboardViewModel(container) }
    val tasksVm = remember(sessionGeneration) { TasksViewModel(container) }
    val coursesVm = remember(sessionGeneration) { CoursesViewModel(container) }
    val assignmentVm = remember(sessionGeneration) { AssignmentViewModel(container) }
    val gradesVm = remember(sessionGeneration) { GradesViewModel(container) }
    val chatVm = remember(sessionGeneration) { ChatViewModel(container) }
    val settingsVm = remember(sessionGeneration) { SettingsViewModel(container, appContext, onThemeChanged) }

    LaunchedEffect(deepLinkAssignCmid, isLoggedIn) {
        if (isLoggedIn && !deepLinkAssignCmid.isNullOrBlank()) {
            val targetCmid = deepLinkAssignCmid
            onDeepLinkConsumed()
            navController.navigate("assignment/$targetCmid")
        }
    }

    Scaffold(
        containerColor = colors.ground,
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(PolinemaMotion.MEDIUM, easing = PolinemaMotion.EaseOut)) { it } + fadeIn(),
                exit = slideOutVertically(tween(PolinemaMotion.SHORT)) { it } + fadeOut(),
            ) {
                val barShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                NavigationBar(
                    containerColor = colors.surfaceCard,
                    tonalElevation = 0.dp,
                    modifier = Modifier.warmShadow(barShape, 0.8f).clip(barShape),
                ) {
                    BOTTOM_TABS.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) haptics.tick()
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.primaryBlue,
                                selectedTextColor = colors.primaryBlue,
                                indicatorColor = colors.primarySoftBg,
                                unselectedIconColor = colors.textSecondary,
                                unselectedTextColor = colors.textSecondary,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                enterTransition = { if (reducedMotion) EnterTransition.None else fadeIn(tween(PolinemaMotion.MEDIUM, easing = PolinemaMotion.EaseOut)) },
                exitTransition = { if (reducedMotion) ExitTransition.None else fadeOut(tween(PolinemaMotion.SHORT)) },
                popEnterTransition = { if (reducedMotion) EnterTransition.None else fadeIn(tween(PolinemaMotion.MEDIUM, easing = PolinemaMotion.EaseOut)) },
                popExitTransition = { if (reducedMotion) ExitTransition.None else fadeOut(tween(PolinemaMotion.SHORT)) },
            ) {
                screen("login") {
                    val loginVm = remember(sessionGeneration) { LoginViewModel(container) }
                    LoginScreen(
                        viewModel = loginVm,
                        onLoginSuccess = {
                            NewTaskWorker.schedulePeriodic(appContext)
                            sessionGeneration++
                            navController.navigate("dashboard") {
                                popUpTo("login") { inclusive = true }
                            }
                        },
                    )
                }

                screen("dashboard") {
                    DashboardScreen(
                        viewModel = dashboardVm,
                        onOpenTask = { cmid -> navController.navigate("assignment/$cmid") },
                        onOpenTasksWithFilter = { filterKey ->
                            runCatching { TaskFilterTab.valueOf(filterKey) }.getOrNull()?.let {
                                tasksVm.selectTab(it)
                            }
                            navController.navigate("tasks") {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenCourse = { courseId -> navController.navigate("course/$courseId") },
                        onOpenProfile = { navController.navigate("more") {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        } },
                    )
                }

                screen("tasks") {
                    TasksScreen(
                        viewModel = tasksVm,
                        onOpenTask = { cmid -> navController.navigate("assignment/$cmid") },
                    )
                }

                screen("courses") {
                    CoursesScreen(
                        viewModel = coursesVm,
                        onOpenCourse = { courseId -> navController.navigate("course/$courseId") },
                    )
                }

                screen("more") {
                    val user = container.sessionStore.load()?.user
                    MoreMenuScreen(
                        studentName = user?.name.orEmpty(),
                        nim = user?.nim.orEmpty(),
                        onOpenGrades = { navController.navigate("grades") },
                        onOpenChat = { navController.navigate("chat") },
                        onOpenSettings = {
                            settingsVm.reload()
                            navController.navigate("settings")
                        },
                    )
                }

                screen(
                    route = "course/{courseId}",
                    arguments = listOf(navArgument("courseId") { type = NavType.StringType }),
                ) { entry ->
                    val courseId = entry.arguments?.getString("courseId").orEmpty()
                    CourseDetailScreen(
                        courseId = courseId,
                        viewModel = coursesVm,
                        onBack = { navController.popBackStack() },
                        onOpenAssignment = { cmid -> navController.navigate("assignment/$cmid") },
                        onOpenViewer = { target -> navController.navigate(viewerRoute(target)) },
                    )
                }

                screen(
                    route = "assignment/{cmid}",
                    arguments = listOf(navArgument("cmid") { type = NavType.StringType }),
                ) { entry ->
                    val cmid = entry.arguments?.getString("cmid").orEmpty()
                    AssignmentDetailScreen(
                        cmid = cmid,
                        viewModel = assignmentVm,
                        onBack = { navController.popBackStack() },
                        onOpenViewer = { target -> navController.navigate(viewerRoute(target)) },
                    )
                }

                screen(
                    route = "viewer?path={path}&name={name}",
                    arguments = listOf(
                        navArgument("path") { type = NavType.StringType; defaultValue = "" },
                        navArgument("name") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    FileViewerScreen(
                        path = entry.arguments?.getString("path").orEmpty(),
                        displayName = entry.arguments?.getString("name").orEmpty(),
                        onBack = { navController.popBackStack() },
                    )
                }

                screen("grades") {
                    GradesScreen(
                        viewModel = gradesVm,
                        onBack = { navController.popBackStack() },
                    )
                }

                screen("chat") {
                    ChatListScreen(
                        viewModel = chatVm,
                        onBack = { navController.popBackStack() },
                        onOpenThread = { convId, title ->
                            navController.navigate("chat/$convId?title=${Uri.encode(title)}")
                        },
                    )
                }

                screen(
                    route = "chat/{convId}?title={title}",
                    arguments = listOf(
                        navArgument("convId") { type = NavType.LongType },
                        navArgument("title") { type = NavType.StringType; defaultValue = "Percakapan" },
                    ),
                ) { entry ->
                    val convId = entry.arguments?.getLong("convId") ?: 0L
                    val title = entry.arguments?.getString("title") ?: "Percakapan"
                    ChatThreadScreen(
                        convId = convId,
                        title = title,
                        viewModel = chatVm,
                        onBack = { navController.popBackStack() },
                    )
                }

                screen("settings") {
                    SettingsScreen(
                        viewModel = settingsVm,
                        onBack = { navController.popBackStack() },
                        onLoggedOut = {
                            sessionGeneration++
                            navController.navigate("login") {
                                popUpTo(0) { inclusive = true }
                            }
                        },
                    )
                }
            }
            }
            }
        }
    }
}

private fun viewerRoute(target: ViewerTarget): String =
    "viewer?path=${Uri.encode(target.path)}&name=${Uri.encode(target.displayName)}"
