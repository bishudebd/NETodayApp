package com.example.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.di.AppContainer
import com.example.domain.model.CategoryGroup
import com.example.domain.model.NetodayCatalog
import com.example.presentation.ArticleDetailViewModel
import com.example.presentation.CategoryListViewModel
import com.example.presentation.HomeViewModel
import com.example.presentation.NotificationHistoryViewModel
import com.example.presentation.SavedViewModel
import com.example.presentation.SearchViewModel
import com.example.presentation.SessionViewModel
import com.example.ui.components.GlobalHeader
import com.example.ui.screens.AboutAppScreen
import com.example.ui.screens.ArticleDetailScreen
import com.example.ui.screens.CategoryDetailScreen
import com.example.ui.screens.CategoryHubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NotificationHistoryScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SavedScreen
import com.example.ui.screens.SearchScreen

object NetodayRoutes {
    const val HOME = "home"
    const val JOBS = "jobs"
    const val UPDATES = "updates"
    const val SAVED = "saved"
    const val PROFILE = "profile"
    const val SEARCH = "search"
    const val NOTIFICATION_HISTORY = "notification_history"
    const val ABOUT_APP = "about_app"
    const val CATEGORY_DETAIL = "category/{categoryKey}"
    const val ARTICLE_DETAIL = "article/{articleId}"

    fun categoryDetail(categoryKey: String): String = "category/$categoryKey"
    fun articleDetail(articleId: Long): String = "article/$articleId"
}

private enum class TopLevelTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME(NetodayRoutes.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    JOBS(NetodayRoutes.JOBS, "Jobs", Icons.Rounded.Work, Icons.Outlined.WorkOutline),
    UPDATES(NetodayRoutes.UPDATES, "Updates", Icons.Rounded.Campaign, Icons.Outlined.Campaign),
    SAVED(NetodayRoutes.SAVED, "Saved", Icons.Rounded.Bookmark, Icons.Outlined.BookmarkBorder),
    PROFILE(NetodayRoutes.PROFILE, "Profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

@Composable
fun NetodayAppRoot(
    container: AppContainer,
    sessionViewModel: SessionViewModel,
    pendingDeepLinkArticleId: Long?,
    onDeepLinkConsumed: () -> Unit,
    pendingDeepLinkCategoryKey: String? = null,
    onCategoryDeepLinkConsumed: () -> Unit = {},
    pendingOpenHomeTrigger: Int = 0,
    onOpenHomeConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val signedInUser by sessionViewModel.signedInUser.collectAsStateWithLifecycle()
    val userSettings by sessionViewModel.userSettings.collectAsStateWithLifecycle()
    val cloudSyncStatus by sessionViewModel.cloudSyncStatus.collectAsStateWithLifecycle()
    val deviceRegistrationState by sessionViewModel.deviceRegistrationState.collectAsStateWithLifecycle()
    val unreadNotificationCount by sessionViewModel.unreadNotificationCount.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route
    val topLevelRoutes = TopLevelTab.entries.map { it.route }.toSet()
    val showTopLevelNav = currentRoute in topLevelRoutes
    val showGlobalHeader = currentRoute != NetodayRoutes.ARTICLE_DETAIL

    // Navigate directly to article when tapped from a push notification or deep link
    LaunchedEffect(pendingDeepLinkArticleId) {
        if (pendingDeepLinkArticleId != null && pendingDeepLinkArticleId > 0L) {
            navController.navigate(NetodayRoutes.articleDetail(pendingDeepLinkArticleId)) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    // Navigate directly to a job or education desk when tapped from a category notification/link
    LaunchedEffect(pendingDeepLinkCategoryKey) {
        if (!pendingDeepLinkCategoryKey.isNullOrBlank()) {
            navController.navigate(NetodayRoutes.categoryDetail(pendingDeepLinkCategoryKey)) {
                launchSingleTop = true
            }
            onCategoryDeepLinkConsumed()
        }
    }

    // Navigate directly to NEToday homepage when tapped from the Daily Morning Notification
    LaunchedEffect(pendingOpenHomeTrigger) {
        if (pendingOpenHomeTrigger > 0) {
            navController.navigate(NetodayRoutes.HOME) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = false
                    saveState = false
                }
                launchSingleTop = true
            }
            onOpenHomeConsumed()
        }
    }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToHome: () -> Unit = {
        if (currentRoute != NetodayRoutes.HOME) {
            navController.navigate(NetodayRoutes.HOME) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = false
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val navigateToArticle: (Long) -> Unit = { articleId ->
        container.adSlotManager.shouldShowInterstitialOnArticleOpen()
        navController.navigate(NetodayRoutes.articleDetail(articleId)) {
            launchSingleTop = true
        }
    }

    val navigateToCategory: (String) -> Unit = { categoryKey ->
        navController.navigate(NetodayRoutes.categoryDetail(categoryKey)) {
            launchSingleTop = true
        }
    }

    val navigateToSearch: () -> Unit = {
        navController.navigate(NetodayRoutes.SEARCH) {
            launchSingleTop = true
        }
    }

    val navigateToNotificationHistory: () -> Unit = {
        navController.navigate(NetodayRoutes.NOTIFICATION_HISTORY) {
            launchSingleTop = true
        }
    }

    val navigateToAboutApp: () -> Unit = {
        navController.navigate(NetodayRoutes.ABOUT_APP) {
            launchSingleTop = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 720.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showTopLevelNav && !useNavigationRail) {
                    Column {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            TopLevelTab.entries.forEach { tab ->
                                val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                                val iconScale by animateFloatAsState(
                                    targetValue = if (selected) 1.08f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    ),
                                    label = "nav_icon_${tab.route}"
                                )
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .graphicsLayer {
                                                    scaleX = iconScale
                                                    scaleY = iconScale
                                                }
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            maxLines = 1
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("bottom_nav_${tab.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showGlobalHeader) {
                    GlobalHeader(
                        isDarkMode = userSettings.darkMode,
                        unreadNotificationCount = unreadNotificationCount,
                        isSearchActive = currentRoute == NetodayRoutes.SEARCH,
                        isNotificationsActive = currentRoute == NetodayRoutes.NOTIFICATION_HISTORY,
                        onLogoClick = navigateToHome,
                        onSearchClick = {
                            if (currentRoute != NetodayRoutes.SEARCH) {
                                navigateToSearch()
                            }
                        },
                        onToggleDarkMode = { sessionViewModel.setDarkMode(!userSettings.darkMode) },
                        onNotificationsClick = {
                            if (currentRoute != NetodayRoutes.NOTIFICATION_HISTORY) {
                                navigateToNotificationHistory()
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    if (showTopLevelNav && useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            Spacer(modifier = Modifier.height(8.dp))
                            TopLevelTab.entries.forEach { tab ->
                                val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("rail_nav_${tab.route}")
                                )
                            }
                        }
                        VerticalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = NetodayRoutes.HOME,
                            modifier = Modifier.fillMaxSize(),
                            enterTransition = {
                                val target = targetState.destination.route
                                if (target in topLevelRoutes) {
                                    fadeIn(animationSpec = tween(200, easing = FastOutSlowInEasing))
                                } else {
                                    slideInHorizontally(
                                        initialOffsetX = { it / 7 },
                                        animationSpec = tween(250, easing = FastOutSlowInEasing)
                                    ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing))
                                }
                            },
                            exitTransition = {
                                val target = targetState.destination.route
                                if (target in topLevelRoutes) {
                                    fadeOut(animationSpec = tween(160))
                                } else {
                                    slideOutHorizontally(
                                        targetOffsetX = { -it / 12 },
                                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                                    ) + fadeOut(animationSpec = tween(180))
                                }
                            },
                            popEnterTransition = {
                                val initial = initialState.destination.route
                                if (initial in topLevelRoutes) {
                                    fadeIn(animationSpec = tween(200))
                                } else {
                                    slideInHorizontally(
                                        initialOffsetX = { -it / 12 },
                                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                                    ) + fadeIn(animationSpec = tween(200))
                                }
                            },
                            popExitTransition = {
                                val initial = initialState.destination.route
                                if (initial in topLevelRoutes) {
                                    fadeOut(animationSpec = tween(160))
                                } else {
                                    slideOutHorizontally(
                                        targetOffsetX = { it / 7 },
                                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                                    ) + fadeOut(animationSpec = tween(180))
                                }
                            }
                        ) {
                            composable(NetodayRoutes.HOME) {
                                val homeVm: HomeViewModel = viewModel(
                                    factory = viewModelFactory {
                                        initializer {
                                            HomeViewModel(
                                                articleRepository = container.articleRepository,
                                                bookmarkSyncRepository = container.bookmarkSyncRepository
                                            )
                                        }
                                    }
                                )
                                HomeScreen(
                                    viewModel = homeVm,
                                    adSlotManager = container.adSlotManager,
                                    homeLayoutStyle = userSettings.homeLayoutStyle,
                                    signedInUser = signedInUser,
                                    onSearchClick = navigateToSearch,
                                    onArticleClick = navigateToArticle,
                                    onCategoryClick = navigateToCategory
                                )
                            }

                        composable(NetodayRoutes.JOBS) {
                            val jobsVm: CategoryListViewModel = viewModel(
                                key = "jobs_hub",
                                factory = viewModelFactory {
                                    initializer {
                                        CategoryListViewModel(
                                            group = CategoryGroup.JOBS,
                                            initialCategoryKey = NetodayCatalog.jobCategories.first().key,
                                            articleRepository = container.articleRepository,
                                            bookmarkSyncRepository = container.bookmarkSyncRepository,
                                            analytics = container.analytics
                                        )
                                    }
                                }
                            )
                            CategoryHubScreen(
                                hubTitle = "Government Jobs",
                                hubSubtitle = "Tripura, Northeast, Central, Banking, UPSC, SSC & more",
                                viewModel = jobsVm,
                                onSearchClick = navigateToSearch,
                                onArticleClick = navigateToArticle,
                                onOpenDedicatedCategory = navigateToCategory
                            )
                        }

                        composable(NetodayRoutes.UPDATES) {
                            val updatesVm: CategoryListViewModel = viewModel(
                                key = "updates_hub",
                                factory = viewModelFactory {
                                    initializer {
                                        CategoryListViewModel(
                                            group = CategoryGroup.EDUCATION,
                                            initialCategoryKey = NetodayCatalog.educationCategories.first().key,
                                            articleRepository = container.articleRepository,
                                            bookmarkSyncRepository = container.bookmarkSyncRepository,
                                            analytics = container.analytics
                                        )
                                    }
                                }
                            )
                            CategoryHubScreen(
                                hubTitle = "Education & Exam Updates",
                                hubSubtitle = "Admit cards, results, syllabus, PYQs & scholarships",
                                viewModel = updatesVm,
                                onSearchClick = navigateToSearch,
                                onArticleClick = navigateToArticle,
                                onOpenDedicatedCategory = navigateToCategory
                            )
                        }

                        composable(NetodayRoutes.SAVED) {
                            val savedVm: SavedViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        SavedViewModel(container.bookmarkSyncRepository)
                                    }
                                }
                            )
                            SavedScreen(
                                viewModel = savedVm,
                                signedInUser = signedInUser,
                                cloudSyncStatus = cloudSyncStatus,
                                onRetryCloudSync = { sessionViewModel.triggerManualCloudSync() },
                                onArticleClick = navigateToArticle,
                                onExploreJobsClick = { navigateToTab(NetodayRoutes.JOBS) }
                            )
                        }

                        composable(NetodayRoutes.PROFILE) {
                            ProfileScreen(
                                signedInUser = signedInUser,
                                userSettings = userSettings,
                                cloudSyncStatus = cloudSyncStatus,
                                deviceRegistrationState = deviceRegistrationState,
                                unreadNotificationCount = unreadNotificationCount,
                                onRetryCloudSync = { sessionViewModel.triggerManualCloudSync() },
                                onRefreshPushRegistration = { sessionViewModel.refreshDevicePushRegistration() },
                                onOpenNotificationHistory = navigateToNotificationHistory,
                                onSelectHomeLayoutStyle = { sessionViewModel.setHomeLayoutStyle(it) },
                                onOpenAboutApp = navigateToAboutApp,
                                onSignOut = { sessionViewModel.signOutSafely(context) },
                                onToggleDarkMode = { sessionViewModel.setDarkMode(it) },
                                onToggleNotifications = { sessionViewModel.setNotificationsEnabled(it) },
                                onToggleNotificationTopic = { sessionViewModel.toggleNotificationTopic(it) },
                                onToggleMorningNotification = { enabled ->
                                    sessionViewModel.setMorningNotificationEnabled(context, enabled)
                                },
                                onSelectMorningNotificationTime = { hour, minute ->
                                    sessionViewModel.setMorningNotificationTime(context, hour, minute)
                                },
                                onToggleBreakingNewsAlerts = { enabled ->
                                    sessionViewModel.setBreakingNewsAlertsEnabled(enabled)
                                }
                            )
                        }

                        composable(NetodayRoutes.ABOUT_APP) {
                            AboutAppScreen(
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(NetodayRoutes.NOTIFICATION_HISTORY) {
                            val historyVm: NotificationHistoryViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        NotificationHistoryViewModel(
                                            historyRepository = container.notificationHistoryRepository,
                                            articleRepository = container.articleRepository
                                        )
                                    }
                                }
                            )
                            NotificationHistoryScreen(
                                viewModel = historyVm,
                                onBack = { navController.popBackStack() },
                                onOpenArticle = navigateToArticle,
                                onOpenCategory = navigateToCategory,
                                onOpenAlertPreferences = { navigateToTab(NetodayRoutes.PROFILE) }
                            )
                        }

                        composable(NetodayRoutes.SEARCH) {
                            val searchVm: SearchViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        SearchViewModel(
                                            articleRepository = container.articleRepository,
                                            bookmarkSyncRepository = container.bookmarkSyncRepository,
                                            analytics = container.analytics
                                        )
                                    }
                                }
                            )
                            SearchScreen(
                                viewModel = searchVm,
                                onBack = { navController.popBackStack() },
                                onArticleClick = navigateToArticle,
                                onCategoryClick = navigateToCategory
                            )
                        }

                        composable(
                            route = NetodayRoutes.CATEGORY_DETAIL,
                            arguments = listOf(navArgument("categoryKey") { type = NavType.StringType })
                        ) { entry ->
                            val categoryKey = entry.arguments?.getString("categoryKey") ?: "tripura-govt-jobs"
                            val category = NetodayCatalog.findByKey(categoryKey)
                                ?: NetodayCatalog.jobCategories.first()
                            val detailVm: CategoryListViewModel = viewModel(
                                key = "cat_detail_$categoryKey",
                                factory = viewModelFactory {
                                    initializer {
                                        CategoryListViewModel(
                                            group = category.group,
                                            initialCategoryKey = category.key,
                                            articleRepository = container.articleRepository,
                                            bookmarkSyncRepository = container.bookmarkSyncRepository,
                                            analytics = container.analytics
                                        )
                                    }
                                }
                            )
                            CategoryDetailScreen(
                                category = category,
                                viewModel = detailVm,
                                onBack = { navController.popBackStack() },
                                onSearchClick = navigateToSearch,
                                onArticleClick = navigateToArticle
                            )
                        }

                        composable(
                            route = NetodayRoutes.ARTICLE_DETAIL,
                            arguments = listOf(navArgument("articleId") { type = NavType.LongType })
                        ) { entry ->
                            val articleId = entry.arguments?.getLong("articleId") ?: 0L
                            val detailVm: ArticleDetailViewModel = viewModel(
                                key = "article_$articleId",
                                factory = viewModelFactory {
                                    initializer {
                                        ArticleDetailViewModel(
                                            articleId = articleId,
                                            articleRepository = container.articleRepository,
                                            bookmarkSyncRepository = container.bookmarkSyncRepository,
                                            analytics = container.analytics,
                                            notificationHistoryRepository = container.notificationHistoryRepository
                                        )
                                    }
                                }
                            )
                            ArticleDetailScreen(
                                viewModel = detailVm,
                                adSlotManager = container.adSlotManager,
                                onBack = { navController.popBackStack() },
                                onRelatedArticleClick = navigateToArticle
                            )
                        }
                        }
                    }
                }
            }
        }
    }
}
