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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import jp.nananek.elaws.data.Session
import jp.nananek.elaws.ui.screens.AddLawScreen
import jp.nananek.elaws.ui.screens.BookmarksScreen
import jp.nananek.elaws.ui.screens.HomeScreen
import jp.nananek.elaws.ui.screens.LawScreen
import jp.nananek.elaws.ui.screens.LoginScreen
import jp.nananek.elaws.ui.screens.SearchScreen
import jp.nananek.elaws.ui.screens.SettingsScreen
import jp.nananek.elaws.ui.screens.TagsScreen
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.AppViewModel
import jp.nananek.elaws.ui.viewmodel.AuthUiState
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

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openLaw(lawId: String, anchor: String?) {
        val encodedId = Uri.encode(lawId)
        val suffix = if (anchor.isNullOrBlank()) "" else "?anchor=${Uri.encode(anchor)}"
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
                onNavigate = ::navigateTopLevel,
                onAddLaw = { navController.navigate("add") },
                onOpenLaw = ::openLaw,
            )
        }
        composable("search") {
            SearchScreen(
                repository = repository,
                onNavigate = ::navigateTopLevel,
                onOpenLaw = ::openLaw,
            )
        }
        composable("bookmarks") {
            BookmarksScreen(
                repository = repository,
                onNavigate = ::navigateTopLevel,
                onOpenLaw = ::openLaw,
            )
        }
        composable("tags") {
            TagsScreen(
                repository = repository,
                onNavigate = ::navigateTopLevel,
            )
        }
        composable("settings") {
            SettingsScreen(
                repository = repository,
                session = session,
                onNavigate = ::navigateTopLevel,
                onLogout = onLogout,
            )
        }
        composable("add") {
            AddLawScreen(
                repository = repository,
                onBack = { navController.popBackStack() },
                onDownloaded = { lawId ->
                    navController.popBackStack()
                    openLaw(lawId, null)
                },
            )
        }
        composable(
            route = "law/{lawId}?anchor={anchor}",
            arguments = listOf(
                navArgument("lawId") { type = NavType.StringType },
                navArgument("anchor") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val lawId = entry.arguments?.getString("lawId") ?: return@composable
            val anchor = entry.arguments?.getString("anchor")
            LawScreen(
                repository = repository,
                lawId = lawId,
                initialAnchor = anchor,
                tabsViewModel = tabsViewModel,
                onOpenLaw = { target -> openLaw(target, null) },
                onBack = { navController.popBackStack() },
            )
        }
    }
}
