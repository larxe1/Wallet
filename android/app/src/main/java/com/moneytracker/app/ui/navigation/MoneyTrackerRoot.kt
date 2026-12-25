package com.moneytracker.app.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.moneytracker.app.data.model.UpcomingBillReminder
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.AppUpdateBanner
import com.moneytracker.app.ui.components.GlobalSearchSheet
import com.moneytracker.app.ui.components.MoneyTrackerLogoMark
import com.moneytracker.app.updater.AppUpdatePhase
import com.moneytracker.app.updater.AppUpdateUiState
import com.moneytracker.app.ui.screens.calendar.CalendarScreen
import com.moneytracker.app.ui.screens.dashboard.DashboardScreen
import com.moneytracker.app.ui.screens.debts.DebtsScreen
import com.moneytracker.app.ui.screens.expenses.ExpensesScreen
import com.moneytracker.app.ui.screens.income.IncomeScreen
import com.moneytracker.app.ui.screens.login.LoginScreen
import com.moneytracker.app.ui.screens.recurring.RecurringScreen
import com.moneytracker.app.ui.screens.settings.SettingsScreen
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.AppContainer
import com.moneytracker.app.viewmodel.AuthViewModel
import com.moneytracker.app.viewmodel.CalendarViewModel
import com.moneytracker.app.viewmodel.DashboardViewModel
import com.moneytracker.app.viewmodel.DebtsViewModel
import com.moneytracker.app.viewmodel.ExpensesViewModel
import com.moneytracker.app.viewmodel.IncomeViewModel
import com.moneytracker.app.viewmodel.RecurringViewModel
import com.moneytracker.app.viewmodel.SettingsViewModel
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private val EMPTY_NAV_ROUTE_FLOW: StateFlow<String?> = MutableStateFlow(null)

private val VALID_NAV_ROUTES = setOf(
    Routes.DASHBOARD,
    Routes.EXPENSES,
    Routes.INCOME,
    Routes.CALENDAR,
    Routes.RECURRING,
    Routes.DEBTS,
    Routes.SETTINGS
)

private object Routes {
    const val DASHBOARD = "dashboard"
    const val EXPENSES = "expenses"
    const val INCOME = "income"
    const val CALENDAR = "calendar"
    const val RECURRING = "recurring"
    const val DEBTS = "debts"
    const val SETTINGS = "settings"
}

private data class PrimaryDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val PRIMARY_DESTINATIONS = listOf(
    PrimaryDestination(Routes.DASHBOARD, "Overview", Icons.Rounded.Dashboard),
    PrimaryDestination(Routes.EXPENSES, "Expenses", Icons.Rounded.ReceiptLong),
    PrimaryDestination(Routes.INCOME, "Income", Icons.Rounded.TrendingUp),
    PrimaryDestination(Routes.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth),
    PrimaryDestination(Routes.RECURRING, "Recurring", Icons.Rounded.Repeat)
)

@Composable
fun MoneyTrackerRoot(
    container: AppContainer,
    pendingNavRoute: StateFlow<String?> = EMPTY_NAV_ROUTE_FLOW,
    onRouteConsumed: () -> Unit = {}
) {
    val authViewModel: AuthViewModel = viewModel(factory = container.viewModelFactory)
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by container.appUpdateManager.uiState.collectAsStateWithLifecycle()
    val onRetryUpdate: () -> Unit = {
        val failedPhase = updateState.phase as? AppUpdatePhase.Failed
        if (failedPhase?.release != null && !failedPhase.isSignatureConflict) {
            container.appUpdateManager.startDownloadAndInstall()
        } else {
            container.appUpdateManager.checkForUpdates(manual = true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.ObsidianCanvas)
    ) {
        if (!authState.isAuthenticated) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                AppUpdateBanner(
                    updateState = updateState,
                    onDownloadAndInstall = { container.appUpdateManager.startDownloadAndInstall() },
                    onCancelDownload = { container.appUpdateManager.cancelDownload() },
                    onOpenUnknownSourcesSettings = { container.appUpdateManager.openUnknownSourcesSettings() },
                    onInstallReadyUpdate = { container.appUpdateManager.installReadyUpdate() },
                    onConfirmPendingUserAction = { container.appUpdateManager.confirmPendingUserAction() },
                    onLaunchFallbackInstaller = { container.appUpdateManager.launchFallbackFileProviderInstaller() },
                    onRetry = onRetryUpdate,
                    onDismiss = { container.appUpdateManager.dismissBanner() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    LoginScreen(viewModel = authViewModel)
                }
            }
        } else {
            AuthenticatedShell(
                container = container,
                updateState = updateState,
                onRetryUpdate = onRetryUpdate,
                pendingNavRoute = pendingNavRoute,
                onRouteConsumed = onRouteConsumed,
                onSignOut = { authViewModel.signOut() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(
    container: AppContainer,
    updateState: AppUpdateUiState,
    onRetryUpdate: () -> Unit,
    pendingNavRoute: StateFlow<String?>,
    onRouteConsumed: () -> Unit,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showGlobalSearchSheet by remember { mutableStateOf(false) }
    var showAlertsSheet by remember { mutableStateOf(false) }
    var dismissedAlertIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val showSnackbar: (String, String?, (() -> Unit)?) -> Unit = remember(snackbarHostState, coroutineScope) {
        { message, actionLabel, onAction ->
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = actionLabel,
                    duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) {
                    onAction?.invoke()
                }
            }
        }
    }
    val showSimpleSnackbar: (String) -> Unit = remember(showSnackbar) {
        { message -> showSnackbar(message, null, null) }
    }
    val showUndoSnackbar: (String, String, () -> Unit) -> Unit = remember(showSnackbar) {
        { message, actionLabel, onAction -> showSnackbar(message, actionLabel, onAction) }
    }

    // Scope feature ViewModels to the authenticated shell so tab switches retain state smoothly.
    val dashboardViewModel: DashboardViewModel = viewModel(factory = container.viewModelFactory)
    val expensesViewModel: ExpensesViewModel = viewModel(factory = container.viewModelFactory)
    val incomeViewModel: IncomeViewModel = viewModel(factory = container.viewModelFactory)
    val calendarViewModel: CalendarViewModel = viewModel(factory = container.viewModelFactory)
    val recurringViewModel: RecurringViewModel = viewModel(factory = container.viewModelFactory)
    val debtsViewModel: DebtsViewModel = viewModel(factory = container.viewModelFactory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = container.viewModelFactory)
    val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val expensesState by expensesViewModel.uiState.collectAsStateWithLifecycle()
    val requestedRoute by pendingNavRoute.collectAsStateWithLifecycle()

    val todayStr = remember { LocalDate.now().format(FinanceMath.ISO_DATE) }
    val tomorrowStr = remember { LocalDate.now().plusDays(1).format(FinanceMath.ISO_DATE) }
    val activeReminders = remember(dashboardState.upcomingReminders, dismissedAlertIds, todayStr) {
        dashboardState.upcomingReminders.filter { r ->
            r.id !in dismissedAlertIds && !container.billReminderStore.isSnoozedOnDate(r.id, todayStr)
        }
    }
    val unreadAlertCount = activeReminders.size
    val debtBadgeCount = if (dashboardState.overdueDebtCount > 0) {
        dashboardState.overdueDebtCount
    } else {
        dashboardState.openDebtCount
    }
    val debtBadgeColor = if (dashboardState.overdueDebtCount > 0) {
        ObsidianColors.Danger
    } else {
        ObsidianColors.Warning
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Routes.DASHBOARD
    val isSettingsRoute = currentRoute == Routes.SETTINGS
    val isDebtsRoute = currentRoute == Routes.DEBTS
    val isSubRoute = isSettingsRoute || isDebtsRoute

    LaunchedEffect(requestedRoute) {
        val target = requestedRoute
        if (!target.isNullOrBlank()) {
            if (target in VALID_NAV_ROUTES) {
                if (target == Routes.DEBTS || target == Routes.SETTINGS) {
                    navController.navigate(target) { launchSingleTop = true }
                } else {
                    navController.navigate(target) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
            onRouteConsumed()
        }
    }

    fun refreshCurrentRoute() {
        when (currentRoute) {
            Routes.DASHBOARD -> dashboardViewModel.refresh()
            Routes.EXPENSES -> expensesViewModel.refresh()
            Routes.INCOME -> incomeViewModel.refresh()
            Routes.CALENDAR -> calendarViewModel.refresh()
            Routes.RECURRING -> recurringViewModel.refresh()
            Routes.DEBTS -> debtsViewModel.refresh()
            Routes.SETTINGS -> settingsViewModel.refresh()
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateToDebts() {
        if (!isDebtsRoute) {
            navController.navigate(Routes.DEBTS) {
                launchSingleTop = true
            }
        }
    }

    fun navigateToSettings() {
        if (!isSettingsRoute) {
            navController.navigate(Routes.SETTINGS) {
                launchSingleTop = true
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 840.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail) {
                NavigationRail(
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding(),
                    containerColor = ObsidianColors.JadeSurface,
                    contentColor = ObsidianColors.TextPrimary,
                    header = {
                        Box(
                            modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MoneyTrackerLogoMark(size = 36.dp)
                        }
                    }
                ) {
                    PRIMARY_DESTINATIONS.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTab(dest.route) },
                            icon = {
                                Icon(
                                    imageVector = dest.icon,
                                    contentDescription = dest.label
                                )
                            },
                            label = {
                                Text(
                                    text = dest.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = ObsidianColors.EmeraldPrimary,
                                selectedTextColor = ObsidianColors.EmeraldPrimary,
                                indicatorColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                                unselectedIconColor = ObsidianColors.TextSecondary,
                                unselectedTextColor = ObsidianColors.TextSecondary
                            )
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    NavigationRailItem(
                        selected = isDebtsRoute,
                        onClick = { navigateToDebts() },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (debtBadgeCount > 0) {
                                        Badge(
                                            containerColor = debtBadgeColor,
                                            contentColor = Color.White
                                        ) {
                                            Text(
                                                text = if (debtBadgeCount > 99) "99+" else debtBadgeCount.toString(),
                                                style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Handshake,
                                    contentDescription = "Debts"
                                )
                            }
                        },
                        label = {
                            Text(
                                text = "Debts",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = ObsidianColors.EmeraldPrimary,
                            selectedTextColor = ObsidianColors.EmeraldPrimary,
                            indicatorColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                            unselectedIconColor = ObsidianColors.TextSecondary,
                            unselectedTextColor = ObsidianColors.TextSecondary
                        )
                    )
                    NavigationRailItem(
                        selected = isSettingsRoute,
                        onClick = { navigateToSettings() },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings"
                            )
                        },
                        label = {
                            Text(
                                text = "Settings",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = ObsidianColors.EmeraldPrimary,
                            selectedTextColor = ObsidianColors.EmeraldPrimary,
                            indicatorColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                            unselectedIconColor = ObsidianColors.TextSecondary,
                            unselectedTextColor = ObsidianColors.TextSecondary
                        )
                    )
                }
                VerticalDivider(
                    thickness = 1.dp,
                    color = ObsidianColors.Hairline
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    val topBarTitle = when (currentRoute) {
                        Routes.SETTINGS -> "Settings"
                        Routes.DEBTS -> "Debts"
                        Routes.EXPENSES -> "Expenses"
                        Routes.INCOME -> "Income"
                        Routes.CALENDAR -> "Calendar"
                        Routes.RECURRING -> "Recurring"
                        else -> "Overview"
                    }
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = ObsidianColors.ObsidianCanvas,
                            titleContentColor = ObsidianColors.TextPrimary,
                            actionIconContentColor = ObsidianColors.TextSecondary,
                            navigationIconContentColor = ObsidianColors.TextPrimary
                        ),
                        navigationIcon = {
                            if (isSubRoute) {
                                IconButton(
                                    onClick = { navController.popBackStack() },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back"
                                    )
                                }
                            }
                        },
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!isSubRoute && !useNavRail && currentRoute == Routes.DASHBOARD) {
                                    MoneyTrackerLogoMark(size = 26.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Text(
                                    text = topBarTitle,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = ObsidianColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            if (!isSubRoute) {
                                val actionBtnSize = if (useNavRail) 48.dp else 42.dp
                                IconButton(
                                    onClick = { showAlertsSheet = true },
                                    modifier = Modifier.size(actionBtnSize)
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (unreadAlertCount > 0) {
                                                Badge(
                                                    containerColor = if (activeReminders.any { it.isOverdue }) {
                                                        ObsidianColors.Danger
                                                    } else {
                                                        ObsidianColors.Warning
                                                    },
                                                    contentColor = Color.White
                                                ) {
                                                    Text(
                                                        text = if (unreadAlertCount > 99) "99+" else unreadAlertCount.toString(),
                                                        style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                    )
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (unreadAlertCount > 0) {
                                                Icons.Rounded.Notifications
                                            } else {
                                                Icons.Rounded.NotificationsNone
                                            },
                                            contentDescription = "Upcoming bill alerts",
                                            tint = if (unreadAlertCount > 0) {
                                                ObsidianColors.TextPrimary
                                            } else {
                                                ObsidianColors.TextSecondary
                                            }
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { showGlobalSearchSheet = true },
                                    modifier = Modifier.size(actionBtnSize)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = "Global Search",
                                        tint = ObsidianColors.TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { refreshCurrentRoute() },
                                    modifier = Modifier.size(actionBtnSize)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh",
                                        tint = ObsidianColors.TextSecondary
                                    )
                                }
                                if (!useNavRail) {
                                    IconButton(
                                        onClick = { navigateToDebts() },
                                        modifier = Modifier.size(actionBtnSize)
                                    ) {
                                        BadgedBox(
                                            badge = {
                                                if (debtBadgeCount > 0) {
                                                    Badge(
                                                        containerColor = debtBadgeColor,
                                                        contentColor = Color.White
                                                    ) {
                                                        Text(
                                                            text = if (debtBadgeCount > 99) "99+" else debtBadgeCount.toString(),
                                                            style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                        )
                                                    }
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Handshake,
                                                contentDescription = "Debts",
                                                tint = ObsidianColors.Warning
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { navigateToSettings() },
                                        modifier = Modifier.size(actionBtnSize)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = "Settings",
                                            tint = ObsidianColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    )
                },
                bottomBar = {
                    if (!useNavRail && !isSubRoute) {
                        Surface(
                            color = ObsidianColors.JadeSurface,
                            tonalElevation = 0.dp
                        ) {
                            Box {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = ObsidianColors.Hairline,
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                                NavigationBar(
                                    containerColor = Color.Transparent,
                                    contentColor = ObsidianColors.TextPrimary,
                                    tonalElevation = 0.dp
                                ) {
                                    PRIMARY_DESTINATIONS.forEach { dest ->
                                        val selected = currentRoute == dest.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateToTab(dest.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = dest.icon,
                                                    contentDescription = dest.label
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = dest.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            alwaysShowLabel = true,
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = ObsidianColors.EmeraldPrimary,
                                                selectedTextColor = ObsidianColors.EmeraldPrimary,
                                                indicatorColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                                                unselectedIconColor = ObsidianColors.TextSecondary,
                                                unselectedTextColor = ObsidianColors.TextSecondary
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                snackbarHost = {
                    SnackbarHost(hostState = snackbarHostState) { data ->
                        Surface(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianColors.JadeElevated,
                            border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                            shadowElevation = 8.dp
                        ) {
                            Snackbar(
                                snackbarData = data,
                                containerColor = Color.Transparent,
                                contentColor = ObsidianColors.TextPrimary,
                                actionColor = ObsidianColors.EmeraldPrimary
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .then(
                            if (useNavRail || isSubRoute) Modifier.navigationBarsPadding()
                            else Modifier
                        )
                ) {
                    AppUpdateBanner(
                        updateState = updateState,
                        onDownloadAndInstall = { container.appUpdateManager.startDownloadAndInstall() },
                        onCancelDownload = { container.appUpdateManager.cancelDownload() },
                        onOpenUnknownSourcesSettings = { container.appUpdateManager.openUnknownSourcesSettings() },
                        onInstallReadyUpdate = { container.appUpdateManager.installReadyUpdate() },
                        onConfirmPendingUserAction = { container.appUpdateManager.confirmPendingUserAction() },
                        onLaunchFallbackInstaller = { container.appUpdateManager.launchFallbackFileProviderInstaller() },
                        onRetry = onRetryUpdate,
                        onDismiss = { container.appUpdateManager.dismissBanner() },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    if (dashboardState.pendingOfflineCount > 0) {
                        ShellOfflineQueueBanner(
                            pendingCount = dashboardState.pendingOfflineCount,
                            onSyncNow = { dashboardViewModel.syncOfflineQueueNow() },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    NavHost(
                        navController = navController,
                        startDestination = Routes.DASHBOARD,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(Routes.DASHBOARD) {
                            DashboardScreen(
                                viewModel = dashboardViewModel,
                                onNavigateToRecurring = { navigateToTab(Routes.RECURRING) },
                                onNavigateToExpenses = { navigateToTab(Routes.EXPENSES) },
                                onNavigateToDebts = { navigateToDebts() },
                                onSnackbar = showSimpleSnackbar
                            )
                        }
                        composable(Routes.EXPENSES) {
                            ExpensesScreen(
                                viewModel = expensesViewModel,
                                onSnackbar = showSimpleSnackbar,
                                onUndoSnackbar = showUndoSnackbar
                            )
                        }
                        composable(Routes.INCOME) {
                            IncomeScreen(
                                viewModel = incomeViewModel,
                                onSnackbar = showSimpleSnackbar,
                                onUndoSnackbar = showUndoSnackbar
                            )
                        }
                        composable(Routes.CALENDAR) {
                            CalendarScreen(
                                viewModel = calendarViewModel,
                                onSnackbar = showSimpleSnackbar
                            )
                        }
                        composable(Routes.RECURRING) {
                            RecurringScreen(
                                viewModel = recurringViewModel,
                                onSnackbar = showSimpleSnackbar
                            )
                        }
                        composable(Routes.DEBTS) {
                            DebtsScreen(
                                viewModel = debtsViewModel,
                                onSnackbar = showSimpleSnackbar
                            )
                        }
                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                appUpdateManager = container.appUpdateManager,
                                onSignOut = onSignOut,
                                onSnackbar = showSimpleSnackbar
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAlertsSheet) {
        UpcomingAlertsSheet(
            reminders = activeReminders,
            onDismissReminder = { reminderId ->
                container.billReminderStore.snoozeReminderUntil(reminderId, tomorrowStr)
                dismissedAlertIds = dismissedAlertIds + reminderId
            },
            onDismissAll = {
                activeReminders.forEach { r ->
                    container.billReminderStore.snoozeReminderUntil(r.id, tomorrowStr)
                }
                dismissedAlertIds = dismissedAlertIds + activeReminders.map { it.id }
            },
            onNavigate = { reminder ->
                showAlertsSheet = false
                when (reminder.kind) {
                    "debt_due" -> navigateToDebts()
                    "credit_card_due" -> navigateToTab(Routes.DASHBOARD)
                    else -> navigateToTab(Routes.RECURRING)
                }
            },
            onDismiss = { showAlertsSheet = false }
        )
    }

    if (showGlobalSearchSheet) {
        GlobalSearchSheet(
            categories = expensesState.categories.ifEmpty { dashboardState.categories },
            paymentMethods = expensesState.paymentMethods.ifEmpty { dashboardState.paymentMethods },
            wallets = expensesState.wallets.ifEmpty { dashboardState.wallets },
            onSearch = { q, filters -> expensesViewModel.searchAllTransactions(q, filters) },
            onSnackbar = showSimpleSnackbar,
            onDismiss = { showGlobalSearchSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpcomingAlertsSheet(
    reminders: List<UpcomingBillReminder>,
    onDismissReminder: (String) -> Unit,
    onDismissAll: () -> Unit,
    onNavigate: (UpcomingBillReminder) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeSurface,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Upcoming Alerts",
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (reminders.isNotEmpty()) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button, onClick = onDismissAll),
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianColors.JadeElevated,
                        border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                    ) {
                        Text(
                            text = "Dismiss all",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (reminders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "All caught up for today",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianColors.TextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(reminders, key = { it.id }) { reminder ->
                        val icon = when (reminder.kind) {
                            "credit_card_due" -> Icons.Rounded.CreditCard
                            "debt_due" -> Icons.Rounded.Handshake
                            else -> Icons.Rounded.Repeat
                        }
                        val accent = when {
                            reminder.isOverdue -> ObsidianColors.Danger
                            reminder.kind == "debt_due" && reminder.debtDirection == FinanceMath.DEBT_DIRECTION_OWED_TO_ME ->
                                ObsidianColors.EmeraldPrimary
                            reminder.kind == "debt_due" -> ObsidianColors.Warning
                            reminder.kind == "credit_card_due" -> ObsidianColors.ElectricViolet
                            else -> ObsidianColors.Warning
                        }
                        val dueLabel = when {
                            reminder.isOverdue -> "Overdue"
                            reminder.daysUntilDue == 0 -> "Due today"
                            reminder.daysUntilDue == 1 -> "Due tomorrow"
                            else -> "Due in ${reminder.daysUntilDue}d"
                        }
                        val kindBadge = reminder.badge ?: when (reminder.kind) {
                            "credit_card_due" -> "Card"
                            "variable_bill" -> "Variable Bill"
                            "flexible_expense" -> "Flexible"
                            "debt_due" -> if (reminder.debtDirection == FinanceMath.DEBT_DIRECTION_I_OWE) {
                                "You owe"
                            } else {
                                "Owed to you"
                            }
                            else -> "Bill"
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button) { onNavigate(reminder) },
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianColors.JadeElevated,
                            border = BorderStroke(
                                1.dp,
                                if (reminder.isOverdue) accent.copy(alpha = 0.45f) else ObsidianColors.Hairline
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = reminder.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "$kindBadge · $dueLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (reminder.isOverdue) ObsidianColors.Danger else ObsidianColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = FinanceMath.formatPhpCurrency(reminder.amount),
                                            style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                            color = accent,
                                            maxLines = 1
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDismissReminder(reminder.id) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss for today",
                                        tint = ObsidianColors.TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShellOfflineQueueBanner(
    pendingCount: Int,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianColors.JadeElevated,
        border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = ObsidianColors.Warning,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "$pendingCount offline ${if (pendingCount == 1) "log" else "logs"} waiting to sync",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button, onClick = onSyncNow),
                shape = RoundedCornerShape(999.dp),
                color = ObsidianColors.EmeraldPrimary
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = ObsidianColors.TextOnAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Sync Now",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianColors.TextOnAccent,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
