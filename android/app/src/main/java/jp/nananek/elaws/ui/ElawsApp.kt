package jp.nananek.elaws.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import jp.nananek.elaws.data.ElawsRepository
import jp.nananek.elaws.data.RecentLawStore
import jp.nananek.elaws.data.Session
import jp.nananek.elaws.ui.screens.AddLawScreen
import jp.nananek.elaws.ui.screens.BookmarksScreen
import jp.nananek.elaws.ui.screens.HomeScreen
import jp.nananek.elaws.ui.screens.LawNameSearchDialog
import jp.nananek.elaws.ui.screens.LawScreen
import jp.nananek.elaws.ui.screens.RoppoTabSheet
import jp.nananek.elaws.ui.screens.LoginScreen
import jp.nananek.elaws.ui.screens.SearchScreen
import jp.nananek.elaws.ui.screens.SettingsScreen
import jp.nananek.elaws.ui.screens.TagsScreen
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.AppViewModel
import jp.nananek.elaws.ui.viewmodel.AuthUiState
import jp.nananek.elaws.ui.viewmodel.RoppoViewModel
import jp.nananek.elaws.ui.viewmodel.TabsViewModel

@Composable
fun ElawsApp(app: AppViewModel) {
    val auth by app.auth.collectAsStateWithLifecycle()
    when (val state = auth) {
        AuthUiState.Loading -> SplashScreen()
        is AuthUiState.LoggedOut -> LoginScreen(state) { serverUrl, username, password ->
            app.login(serverUrl, username, password)
        }
        is AuthUiState.LoggedIn -> MainNavigation(
            repository = app.repository,
            session = state.session,
            onLogout = app::logout,
        )
    }
}

@Composable
private fun SplashScreen() {
    Surface(Modifier.fillMaxSize(), color = ElawsBg) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(ElawsAccent, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("読み込み中…", style = MaterialTheme.typography.bodyLarge, color = ElawsMuted)
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(color = ElawsAccent, strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun MainNavigation(
    repository: ElawsRepository,
    session: Session,
    onLogout: () -> Unit,
) {
    val navController = rememberNavController()
    val tabsViewModel: TabsViewModel = viewModel(factory = TabsViewModel.factory(repository))
    val context = LocalContext.current
    val roppoViewModel: RoppoViewModel = viewModel(
        factory = RoppoViewModel.factory(repository, context),
    )
    val recentStore = remember { RecentLawStore(context) }
    var recentLaw by remember { mutableStateOf(recentStore.load()) }
    var showTabs by rememberSaveable { mutableStateOf(false) }
    var showLawSearch by rememberSaveable { mutableStateOf(false) }
    var searchSeed by rememberSaveable { mutableStateOf("") }
    var searchAllScope by rememberSaveable { mutableStateOf(false) }
    var currentLawId by rememberSaveable { mutableStateOf("") }

    fun openLawSearch(seed: String = "", allScope: Boolean = false) {
        searchSeed = seed
        searchAllScope = allScope
        showLawSearch = true
    }

    fun navigateTopLevel(route: String) {
        currentLawId = ""
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openLaw(lawId: String, anchor: String?, auto: Boolean = false) {
        currentLawId = lawId
        val encodedId = Uri.encode(lawId)
        val params = buildList {
            if (!anchor.isNullOrBlank()) add("anchor=${Uri.encode(anchor)}")
            if (auto) add("auto=1")
        }
        val suffix = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        navController.navigate("law/$encodedId$suffix")
    }

    NavHost(
        navController = navController,
        startDestination = "home",
        modifier = Modifier.fillMaxSize(),
    ) {
        composable("home") {
            HomeScreen(
                repository = repository,
                roppoViewModel = roppoViewModel,
                recentLaw = recentLaw,
                onOpenRecent = { recentLaw?.let { openLaw(it.lawId, null) } },
                onClearRecent = {
                    recentStore.clear()
                    recentLaw = null
                },
                onNavigate = ::navigateTopLevel,
                onAddLaw = { navController.navigate("add") },
                onOpenLaw = ::openLaw,
                onOpenTabs = { showTabs = true },
                onOpenSearch = { openLawSearch() },
            )
        }
        composable("search") {
            SearchScreen(
                repository = repository,
                onNavigate = ::navigateTopLevel,
                onOpenLaw = { id, anchor -> openLaw(id, anchor) },
                onOpenSearch = { openLawSearch() },
                onOpenTabs = { showTabs = true },
            )
        }
        composable("bookmarks") {
            BookmarksScreen(
                repository = repository,
                onNavigate = ::navigateTopLevel,
                onOpenLaw = { id, anchor -> openLaw(id, anchor) },
                onOpenSearch = { openLawSearch() },
                onOpenTabs = { showTabs = true },
            )
        }
        composable("tags") {
            TagsScreen(
                repository = repository,
                onNavigate = ::navigateTopLevel,
                onOpenSearch = { openLawSearch() },
                onOpenTabs = { showTabs = true },
            )
        }
        composable("settings") {
            SettingsScreen(
                repository = repository,
                session = session,
                onNavigate = ::navigateTopLevel,
                onOpenSearch = { openLawSearch() },
                onOpenTabs = { showTabs = true },
                onLogout = onLogout,
            )
        }
        composable("add") {
            AddLawScreen(
                repository = repository,
                onBack = { navController.popBackStack() },
                onDownloaded = { lawId, auto ->
                    navController.popBackStack()
                    openLaw(lawId, null, auto)
                },
            )
        }
        composable(
            route = "law/{lawId}?anchor={anchor}&auto={auto}",
            arguments = listOf(
                navArgument("lawId") { type = NavType.StringType },
                navArgument("anchor") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("auto") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val lawId = entry.arguments?.getString("lawId") ?: return@composable
            val anchor = entry.arguments?.getString("anchor")
            val auto = entry.arguments?.getString("auto") == "1"
            LawScreen(
                repository = repository,
                lawId = lawId,
                initialAnchor = anchor,
                auto = auto,
                tabsViewModel = tabsViewModel,
                roppoViewModel = roppoViewModel,
                onOpenLaw = { target -> openLaw(target, null) },
                onOpenTabs = { showTabs = true },
                onLawOpened = { id, title ->
                    recentStore.save(id, title)
                    recentLaw = RecentLawStore.RecentLaw(id, title)
                },
                onBack = {
                    currentLawId = ""
                    navController.popBackStack()
                },
            )
        }
    }

    if (showTabs) {
        RoppoTabSheet(
            roppoViewModel = roppoViewModel,
            tabsViewModel = tabsViewModel,
            currentLawId = currentLawId.ifBlank { null },
            onOpenLaw = { target, auto ->
                showTabs = false
                openLaw(target, null, auto)
            },
            onSearchAll = { q ->
                showTabs = false
                openLawSearch(q, allScope = true)
            },
            onDismiss = { showTabs = false },
        )
    }
    if (showLawSearch) {
        LawNameSearchDialog(
            repository = repository,
            roppoViewModel = roppoViewModel,
            tabsViewModel = tabsViewModel,
            initialQuery = searchSeed,
            initialScopeAll = searchAllScope,
            onDismiss = { showLawSearch = false },
            onOpenLaw = { target, auto ->
                showLawSearch = false
                openLaw(target, null, auto)
            },
        )
    }
}
