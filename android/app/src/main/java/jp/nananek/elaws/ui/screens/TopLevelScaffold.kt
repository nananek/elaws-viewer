package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import jp.nananek.elaws.ui.components.ElawsBottomBar
import jp.nananek.elaws.ui.components.ElawsTopAppBar
import jp.nananek.elaws.ui.theme.ElawsBg

@Composable
fun TopLevelScaffold(
    currentRoute: String,
    title: String,
    onNavigate: (String) -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = ElawsBg,
        topBar = { ElawsTopAppBar(title = title, actions = actions) },
        bottomBar = { ElawsBottomBar(currentRoute, onNavigate) },
        snackbarHost = snackbarHost,
        content = content,
    )
}
