package com.baytna.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.house.arch
import com.baytna.app.ui.theme.LocalHouseColors
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import kotlinx.coroutines.flow.first
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavController
import androidx.navigation.navArgument
import com.baytna.app.AppContainer
import com.baytna.app.R
import com.baytna.app.ui.screens.CapturedScreen
import com.baytna.app.ui.screens.MonthReviewScreen
import com.baytna.app.ui.screens.PeriodReviewScreen
import com.baytna.app.ui.screens.HoldingDetailScreen
import com.baytna.app.ui.screens.HoldingEditScreen
import com.baytna.app.ui.screens.InvestmentsScreen
import com.baytna.app.ui.screens.InvestImportScreen
import com.baytna.app.ui.screens.SubscriptionsScreen
import com.baytna.app.ui.screens.DebtDetailScreen
import com.baytna.app.ui.screens.DebtsScreen
import com.baytna.app.ui.screens.RatesScreen
import com.baytna.app.ui.screens.GameyaDetailScreen
import com.baytna.app.ui.screens.GameyasScreen
import com.baytna.app.ui.screens.AccountDetailScreen
import com.baytna.app.ui.screens.ActivityScreen
import com.baytna.app.ui.screens.GoalDetailScreen
import com.baytna.app.ui.screens.RecurringScreen
import com.baytna.app.ui.screens.ReportsScreen
import com.baytna.app.ui.screens.AccountsScreen
import com.baytna.app.ui.screens.BudgetsScreen
import com.baytna.app.ui.screens.CategoriesScreen
import com.baytna.app.ui.screens.CloudScreen
import com.baytna.app.ui.screens.HomeScreen
import com.baytna.app.ui.screens.InsightsScreen
import com.baytna.app.ui.screens.MembersScreen
import com.baytna.app.ui.screens.DataScreen
import com.baytna.app.ui.screens.FamilyScreen
import com.baytna.app.ui.screens.OnboardingScreen
import com.baytna.app.ui.screens.TourScreen
import com.baytna.app.ui.screens.TransactionEditScreen
import com.baytna.app.ui.screens.TransactionsScreen

private data class Tab(val route: String, val label: Int, val icon: ImageVector, val solid: ImageVector)

/** Two tabs on each side of the + button. */
private val tabs = listOf(
    Tab("home", R.string.tab_home, Ph.House, Ph.HouseSolid),
    Tab("transactions", R.string.tab_diary, Ph.Receipt, Ph.ReceiptSolid),
    Tab("savings", R.string.tab_roof, Ph.Plant, Ph.PlantSolid),
    Tab("family", R.string.tab_family, Ph.UsersThree, Ph.UsersThreeSolid),
)

/** Pages that keep the bottom bar, with the tab each belongs to: Home's rooms open Budgets, and the Diary opens Insights. */
private val tabOf = tabs.associate { it.route to it.route } + mapOf("budgets" to "home", "insights" to "transactions")
private val barRoutes = tabOf.keys

/** A screen a notification asked to open; read once by the scaffold, then cleared. */
object OpenRoute {
    val pending = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

object Routes {
    fun editTransaction(id: String? = null, duplicateOf: String? = null, type: String? = null, draft: String? = null): String {
        val q = listOfNotNull(id?.let { "id=$it" }, duplicateOf?.let { "dup=$it" }, type?.let { "type=$it" }, draft?.let { "draft=$it" })
        return "tx" + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }
    fun account(id: String) = "account/$id"
    fun room(categoryId: String) = "room/${android.net.Uri.encode(categoryId)}"
    fun review(month: java.time.YearMonth) = "review/$month"
    fun period(span: com.baytna.domain.finance.ReviewSpan) = "period/${span.id}"

    /** History opened with filters, from a tapped Insights or Home figure. "none" stands for uncategorized. */
    fun history(f: com.baytna.domain.finance.HistoryFilter): String {
        val q = listOfNotNull(
            (if (f.uncategorized) "none" else f.categoryId)?.let { "cat=${android.net.Uri.encode(it)}" },
            f.payerId?.let { "payer=${android.net.Uri.encode(it)}" },
            f.ownership?.let { "own=${it.name}" },
            f.accountId?.let { "acct=${android.net.Uri.encode(it)}" },
            if (f.spendingOnly) "spend=1" else null,
        )
        return "history" + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }
}

/** Switch to a bottom-bar tab from inside a screen, keeping each tab's saved state. */
fun NavController.navigateTabRoute(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun BaytnaRoot(
    container: AppContainer,
    quickAdd: String? = null,
    onQuickAddOpened: () -> Unit = {},
    reviewCaptured: Boolean = false,
    onReviewOpened: () -> Unit = {},
) {
    val vm: MainViewModel = viewModel(factory = viewModelFactory { initializer { MainViewModel(container) } })
    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        AppState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        AppState.NeedsOnboarding -> OnboardingScreen(vm)
        is AppState.Ready -> CompositionLocalProvider(LocalHideAmounts provides s.settings.hideAmounts) { MainScaffold(vm, s, quickAdd, onQuickAddOpened, reviewCaptured, onReviewOpened) }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MainScaffold(
    vm: MainViewModel,
    state: AppState.Ready,
    quickAdd: String?,
    onQuickAddOpened: () -> Unit,
    reviewCaptured: Boolean,
    onReviewOpened: () -> Unit,
) {
    val nav = rememberNavController()
    // The home-screen widget opens the transaction editor straight away.
    LaunchedEffect(quickAdd) {
        if (quickAdd != null) {
            nav.currentBackStackEntryFlow.first() // wait until the nav graph is set
            nav.navigate(Routes.editTransaction(type = quickAdd)) { launchSingleTop = true }
            onQuickAddOpened()
        }
    }
    // A notification that names a screen (the month recap opens its review) goes straight there.
    val openRoute by OpenRoute.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openRoute) {
        val route = openRoute ?: return@LaunchedEffect
        nav.currentBackStackEntryFlow.first()
        if (route in barRoutes) nav.navigateTab(route) else nav.navigate(route) { launchSingleTop = true }
        OpenRoute.pending.value = null
    }
    // A shared alert or the "to review" notification opens the captured inbox.
    LaunchedEffect(reviewCaptured) {
        if (reviewCaptured) {
            nav.currentBackStackEntryFlow.first()
            nav.navigate("captured") { launchSingleTop = true }
            onReviewOpened()
        }
    }
    // A portfolio screenshot shared into the app opens the import screen.
    val sharedScreenshot by com.baytna.app.capture.ScreenshotImport.pending.collectAsStateWithLifecycle()
    LaunchedEffect(sharedScreenshot) {
        if (sharedScreenshot != null) {
            nav.currentBackStackEntryFlow.first()
            nav.navigate("invest/import") { launchSingleTop = true }
        }
    }
    // The app tour opens by itself once, right after setup (or the first launch after it was added),
    // unless the phone was opened from the widget or a notification for something else.
    val openedForRoute = remember { OpenRoute.pending.value != null }
    LaunchedEffect(Unit) {
        if (!state.settings.tourSeen && quickAdd == null && !reviewCaptured && !openedForRoute && com.baytna.app.capture.ScreenshotImport.pending.value == null) {
            nav.currentBackStackEntryFlow.first()
            nav.navigate("tour") { launchSingleTop = true }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(vm) {
        vm.errors.collect { snackbar.showSnackbar(errorMessage(context, it)) }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val onTab = currentRoute in barRoutes
    // The sky of Home and the Diary and the wall of Add and of a room continue behind the status bar; the bottom edge keeps the page's own color.
    val page = MaterialTheme.colorScheme.background
    val top = when {
        currentRoute == "home" || currentRoute == "transactions" || currentRoute?.startsWith("history") == true -> LocalHouseColors.current.sky
        currentRoute?.startsWith("tx?") == true || currentRoute?.startsWith("room/") == true -> LocalHouseColors.current.wall
        currentRoute == "savings" -> LocalHouseColors.current.dusk
        currentRoute == "family" -> LocalHouseColors.current.wall
        else -> page
    }
    Scaffold(
        modifier = Modifier.drawBehind {
            drawRect(page)
            drawRect(top, size = size.copy(height = size.height / 2))
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (onTab) {
                BottomBar(selected = tabOf[currentRoute], onTab = nav::navigateTab) {
                    nav.navigate(Routes.editTransaction())
                }
            }
        },
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        // Consume what the scaffold already padded, so top bars and imePadding inside screens don't add the
        // status bar or navigation bar a second time.
        // Card-to-page transitions (account card on Home -> account page) share bounds across these destinations.
        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedScope provides this) {
                NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
                    composable("home") { CompositionLocalProvider(LocalNavAnimatedScope provides this) { HomeScreen(vm, state, nav) } }
                    composable("transactions") { TransactionsScreen(vm, state, nav) }
                    composable("budgets") { BudgetsScreen(vm, state) }
                    composable("insights") { InsightsScreen(vm, state, nav) }
                    composable(
                        "history?cat={cat}&payer={payer}&own={own}&acct={acct}&spend={spend}",
                        arguments = listOf("cat", "payer", "own", "acct", "spend").map {
                            navArgument(it) { type = NavType.StringType; nullable = true; defaultValue = null }
                        },
                    ) { entry ->
                        val args = entry.arguments
                        val cat = args?.getString("cat")
                        val filter = com.baytna.domain.finance.HistoryFilter(
                            categoryId = cat?.takeIf { it != "none" },
                            uncategorized = cat == "none",
                            payerId = args?.getString("payer"),
                            ownership = args?.getString("own")?.let { o ->
                                com.baytna.domain.model.Ownership.entries.firstOrNull { it.name == o }
                            },
                            accountId = args?.getString("acct"),
                            spendingOnly = args?.getString("spend") == "1",
                        )
                        TransactionsScreen(vm, state, nav, initial = filter, standalone = true)
                    }
                    composable("settings") { com.baytna.app.ui.screens.SettingsScreen(vm, state, nav) }
                    composable("family") { FamilyScreen(vm, state, nav) }
                    composable("tour") {
                        TourScreen(
                            onFinish = { vm.setTourSeen(); nav.popBackStack() },
                            onOpen = { route ->
                                vm.setTourSeen()
                                nav.popBackStack()
                                if (route in barRoutes) nav.navigateTab(route) else nav.navigate(route)
                            },
                        )
                    }
                    composable(
                        "tx?id={id}&dup={dup}&type={type}&draft={draft}",
                        arguments = listOf(
                            navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null },
                            navArgument("dup") { type = NavType.StringType; nullable = true; defaultValue = null },
                            navArgument("type") { type = NavType.StringType; nullable = true; defaultValue = null },
                            navArgument("draft") { type = NavType.StringType; nullable = true; defaultValue = null },
                        ),
                    ) { entry ->
                        val draftId = entry.arguments?.getString("draft")
                        val extras by vm.extras.collectAsStateWithLifecycle()
                        val draft = remember(draftId) { draftId?.let { id -> extras.drafts.firstOrNull { it.id == id } } }
                        TransactionEditScreen(
                            vm = vm,
                            state = state,
                            editId = entry.arguments?.getString("id"),
                            duplicateOf = entry.arguments?.getString("dup"),
                            initialType = entry.arguments?.getString("type"),
                            nav = nav,
                            draft = draft,
                        )
                    }
                    composable("accounts") { AccountsScreen(vm, state, nav) }
                    composable("period/{id}") { entry -> PeriodReviewScreen(vm, state, entry.arguments?.getString("id") ?: "", nav) }
                    composable("review/{month}") { entry -> MonthReviewScreen(vm, state, entry.arguments?.getString("month") ?: "", nav) }
                    composable("account/{id}") { entry ->
                        CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                            AccountDetailScreen(vm, state, entry.arguments?.getString("id") ?: "", nav)
                        }
                    }
                    composable("room/{id}") { entry -> com.baytna.app.ui.screens.RoomScreen(vm, state, entry.arguments?.getString("id") ?: "", nav) }
                    composable("categories") { CategoriesScreen(vm, state, nav) }
                    composable("members") { MembersScreen(vm, state, nav) }
                    composable("savings") { com.baytna.app.ui.screens.RoofScreen(vm, state, nav) }
                    composable("new-goal") { com.baytna.app.ui.screens.GoalForm(vm, state, null) { nav.popBackStack() } }
                    composable("forecast") { com.baytna.app.ui.screens.ForecastScreen(vm, state, nav) }
                    composable("savings-plan") { com.baytna.app.ui.screens.SavingsPlanScreen(vm, state, nav) }
                    composable("salary-day") { com.baytna.app.ui.screens.SalaryDayScreen(vm, state, nav) }
                    composable("goal/{id}") { entry -> GoalDetailScreen(vm, state, entry.arguments?.getString("id") ?: "", nav) }
                    composable("yearly") { com.baytna.app.ui.screens.YearlyCostsScreen(vm, state, nav) }
                    composable("yearly/{id}") { entry ->
                        com.baytna.app.ui.screens.YearlyCostDetailScreen(vm, state, entry.arguments?.getString("id") ?: "", nav)
                    }
                    composable("recurring") { RecurringScreen(vm, state, nav) }
                    composable("subscriptions") { SubscriptionsScreen(vm, state, nav) }
                    composable("captured") { CapturedScreen(vm, state, nav) }
                    composable("debts") { DebtsScreen(vm, state, nav) }
                    composable("rates") { RatesScreen(vm, state, nav) }
                    composable("investments") { InvestmentsScreen(vm, state, nav) }
                    composable("freedom") { com.baytna.app.ui.screens.FreedomScreen(vm, state, nav) }
                    composable("zakat") { com.baytna.app.ui.screens.ZakatScreen(vm, state, nav) }
                    composable("holding/new") { HoldingEditScreen(vm, state, null, nav) }
                    composable("invest/import") { InvestImportScreen(vm, state, nav) }
                    composable("holding/edit/{id}") { entry -> HoldingEditScreen(vm, state, entry.arguments?.getString("id"), nav) }
                    composable("holding/{id}") { entry -> HoldingDetailScreen(vm, state, entry.arguments?.getString("id") ?: "", nav) }
                    composable("debt/{id}") { entry -> DebtDetailScreen(vm, state, entry.arguments?.getString("id") ?: "", nav) }
                    composable("gameyas") { GameyasScreen(vm, state, nav) }
                    composable("gameya/{id}") { entry -> GameyaDetailScreen(vm, state, entry.arguments?.getString("id") ?: "", nav) }
                    composable("activity") { ActivityScreen(vm, state, nav) }
                    composable("reports") { ReportsScreen(vm, state, nav) }
                    composable("data") { DataScreen(vm, state, nav) }
                    composable("cloud") {
                        val cloudVm: CloudViewModel = viewModel(factory = viewModelFactory { initializer { CloudViewModel(vm.container) } })
                        CloudScreen(cloudVm, state.snapshot.household, state.snapshot.members, state.me.id, state.pendingSync) { nav.popBackStack() }
                    }
                }
            }
        }
    }
}

/** The four tabs with the + in the middle, drawn as the house's front door. */
@Composable
private fun BottomBar(selected: String?, onTab: (String) -> Unit, onAdd: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().navigationBarsPadding().height(68.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, tab ->
                    if (i == tabs.size / 2) {
                        val add = stringResource(R.string.add_transaction)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(width = 56.dp, height = 60.dp).clip(arch(8.dp)).background(MaterialTheme.colorScheme.primary)
                                    .clickable(role = Role.Button, onClickLabel = add, onClick = onAdd),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Ph.Plus, add, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                        }
                    }
                    val on = tab.route == selected
                    val color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.Tab) { onTab(tab.route) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(if (on) tab.solid else tab.icon, null, Modifier.size(26.dp), tint = color)
                        CompositionLocalProvider(LocalContentColor provides color) { TabLabel(stringResource(tab.label), on) }
                    }
                }
            }
        }
    }
}

/** One line, always: the tabs share about 72dp each, so large system font sizes are capped at 115% here. */
@Composable
private fun TabLabel(text: String, bold: Boolean) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
