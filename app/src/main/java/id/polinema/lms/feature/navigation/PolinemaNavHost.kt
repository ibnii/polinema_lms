package id.polinema.lms.feature.navigation

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import id.polinema.lms.core.ui.components.rememberHaptics
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import id.polinema.lms.core.ui.components.LocalNavAnimatedVisibilityScope
import id.polinema.lms.core.ui.components.LocalSharedTransitionScope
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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import id.polinema.lms.feature.presensi.PresensiScreen
import id.polinema.lms.feature.presensi.PresensiViewModel
import id.polinema.lms.feature.more.AboutScreen
import id.polinema.lms.feature.more.MoreMenuScreen
import id.polinema.lms.feature.settings.SettingsScreen
import id.polinema.lms.core.update.AppUpdater
import id.polinema.lms.core.update.ReleaseInfo
import id.polinema.lms.feature.update.UpdatePromptDialog
import id.polinema.lms.feature.update.UpdateScreen
import id.polinema.lms.feature.update.UpdateViewModel
import id.polinema.lms.feature.settings.SettingsViewModel
import id.polinema.lms.feature.tasks.TaskFilterTab
import id.polinema.lms.feature.tasks.TasksScreen
import id.polinema.lms.feature.tasks.TasksViewModel

private const val HOME_ROUTE = "home"
private const val TAB_TASKS = 1
private const val TAB_MORE = 3

private val BOTTOM_TABS = listOf(
    FloatingNavItem("dashboard", "Beranda", Icons.Outlined.Home, Icons.Filled.Home),
    FloatingNavItem("tasks", "Tugas", Icons.Outlined.AssignmentTurnedIn, Icons.Filled.AssignmentTurnedIn),
    FloatingNavItem("courses", "Matkul", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
    FloatingNavItem("more", "Lainnya", Icons.Outlined.MoreHoriz, Icons.Filled.MoreHoriz),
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
    openUpdate: Boolean,
    onUpdateLinkConsumed: () -> Unit,
    onThemeChanged: (ThemeMode) -> Unit,
) {
    val navController = rememberNavController()
    val colors = PolinemaTheme.colors
    val reducedMotion = LocalReducedMotion.current
    var sessionGeneration by remember { mutableIntStateOf(0) }
    val isLoggedIn = remember(sessionGeneration) { container.sessionStore.load() != null }
    val startDestination = remember { if (isLoggedIn) HOME_ROUTE else "login" }

    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    val showBottomBar = currentRoute == HOME_ROUTE

    // Keempat tab utama hidup dalam satu pager agar bisa digeser kiri/kanan.
    val pagerState = rememberPagerState(pageCount = { BOTTOM_TABS.size })
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val goToTab: (Int) -> Unit = { index ->
        scope.launch {
            if (reducedMotion) pagerState.scrollToPage(index)
            else pagerState.animateScrollToPage(index, animationSpec = tween(PolinemaMotion.LONG, easing = PolinemaMotion.EaseOut))
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.drop(1).collect { haptics.tick() }
    }

    // Dibuat saat layarnya pertama dibuka, bukan semuanya saat aplikasi mulai.
    val dashboardVm by remember(sessionGeneration) { lazy { DashboardViewModel(container) } }
    val tasksVm by remember(sessionGeneration) { lazy { TasksViewModel(container) } }
    val coursesVm by remember(sessionGeneration) { lazy { CoursesViewModel(container) } }
    val assignmentVm by remember(sessionGeneration) { lazy { AssignmentViewModel(container) } }
    val gradesVm by remember(sessionGeneration) { lazy { GradesViewModel(container) } }
    val presensiVm by remember(sessionGeneration) { lazy { PresensiViewModel(container) } }
    val chatVm by remember(sessionGeneration) { lazy { ChatViewModel(container) } }
    val settingsVm by remember(sessionGeneration) { lazy { SettingsViewModel(container, appContext, onThemeChanged) } }

    LaunchedEffect(deepLinkAssignCmid, isLoggedIn) {
        if (isLoggedIn && !deepLinkAssignCmid.isNullOrBlank()) {
            val targetCmid = deepLinkAssignCmid
            onDeepLinkConsumed()
            navController.navigate("assignment/$targetCmid")
        }
    }

    LaunchedEffect(openUpdate) {
        if (openUpdate) {
            onUpdateLinkConsumed()
            navController.navigate("update") { launchSingleTop = true }
        }
    }

    // Cek rilis baru sekali tiap aplikasi dibuka; tampilkan pop up bila ada versi lebih baru.
    val updater = remember { AppUpdater(appContext) }
    var promptRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var updateCheckDone by remember { mutableIntStateOf(0) }
    // Titik merah di menu Lainnya: dibaca ulang tiap pindah layar & setelah pengecekan selesai.
    val availableUpdate = remember(currentRoute, updateCheckDone) { updater.availableVersion() }
    LaunchedEffect(Unit) {
        if (updater.isDebugBuild) return@LaunchedEffect
        val release = try {
            updater.checkForUpdate()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // offline / batas API GitHub: diam saja, worker berkala tetap memberi notifikasi.
        }
        updateCheckDone++
        if (release == null) return@LaunchedEffect
        if (updater.shouldPrompt(release.tag)) {
            updater.markNotified(release.tag) // pop up sudah tampil: notifikasi versi ini tidak perlu lagi.
            promptRelease = release
        }
    }
    promptRelease?.let { release ->
        if (currentRoute == "update") {
            promptRelease = null
        } else {
            UpdatePromptDialog(
                release = release,
                installedVersion = updater.installedVersion,
                onUpdate = {
                    promptRelease = null
                    navController.navigate("update") { launchSingleTop = true }
                },
                onLater = {
                    updater.markPromptDismissed(release.tag)
                    promptRelease = null
                },
            )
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
                FloatingNavBar(
                    items = BOTTOM_TABS,
                    selectedIndex = pagerState.targetPage,
                    position = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                    onSelect = goToTab,
                )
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
                    val loginVm by remember(sessionGeneration) { lazy { LoginViewModel(container) } }
                    LoginScreen(
                        viewModel = loginVm,
                        onLoginSuccess = {
                            NewTaskWorker.schedulePeriodic(appContext)
                            sessionGeneration++
                            navController.navigate(HOME_ROUTE) {
                                popUpTo("login") { inclusive = true }
                            }
                        },
                    )
                }

                screen(HOME_ROUTE) {
                    // Kembali dari tab selain Beranda membawa ke Beranda dulu, seperti sebelumnya.
                    BackHandler(enabled = pagerState.currentPage != 0) { goToTab(0) }
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        key = { BOTTOM_TABS[it].route },
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        when (BOTTOM_TABS[page].route) {
                            "dashboard" -> DashboardScreen(
                                viewModel = dashboardVm,
                                onOpenTask = { cmid -> navController.navigate("assignment/$cmid") },
                                onOpenTasksWithFilter = { filterKey ->
                                    runCatching { TaskFilterTab.valueOf(filterKey) }.getOrNull()?.let {
                                        tasksVm.selectTab(it)
                                    }
                                    goToTab(TAB_TASKS)
                                },
                                onOpenCourse = { courseId -> navController.navigate("course/$courseId") },
                                onOpenProfile = { goToTab(TAB_MORE) },
                            )
                            "tasks" -> TasksScreen(
                                viewModel = tasksVm,
                                onOpenTask = { cmid -> navController.navigate("assignment/$cmid") },
                            )
                            "courses" -> CoursesScreen(
                                viewModel = coursesVm,
                                onOpenCourse = { courseId -> navController.navigate("course/$courseId") },
                            )
                            "more" -> {
                                val user = container.sessionStore.load()?.user
                                MoreMenuScreen(
                                    studentName = user?.name.orEmpty(),
                                    nim = user?.nim.orEmpty(),
                                    onOpenGrades = { navController.navigate("grades") },
                                    onOpenPresensi = { navController.navigate("presensi") { launchSingleTop = true } },
                                    onOpenChat = { navController.navigate("chat") },
                                    onOpenSettings = {
                                        settingsVm.reload()
                                        navController.navigate("settings")
                                    },
                                    installedVersion = updater.installedVersion,
                                    availableUpdate = availableUpdate,
                                    onOpenUpdate = { navController.navigate("update") { launchSingleTop = true } },
                                    onOpenAbout = { navController.navigate("about") { launchSingleTop = true } },
                                )
                            }
                        }
                    }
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

                screen("presensi") {
                    PresensiScreen(
                        viewModel = presensiVm,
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
                screen("about") {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
                screen("update") {
                    val updateVm = remember { UpdateViewModel(appContext) }
                    UpdateScreen(viewModel = updateVm, onBack = { navController.popBackStack() })
                }
            }
            }
            }
        }
    }
}

private fun viewerRoute(target: ViewerTarget): String =
    "viewer?path=${Uri.encode(target.path)}&name=${Uri.encode(target.displayName)}"
