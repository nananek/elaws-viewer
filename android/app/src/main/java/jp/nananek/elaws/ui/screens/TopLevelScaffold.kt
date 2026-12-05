package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Search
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
    onMenu: (() -> Unit)? = null,
    onOpenSearch: (() -> Unit)? = null,
    onOpenTabs: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = ElawsBg,
        topBar = {
            ElawsTopAppBar(
                title = title,
                onMenu = onMenu,
                actions = {
                    if (onOpenSearch != null) {
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Outlined.Search, contentDescription = "法令名検索")
                        }
                    }
                    if (onOpenTabs != null) {
                        IconButton(onClick = onOpenTabs) {
                            Icon(Icons.AutoMirrored.Outlined.List, contentDescription = "タブ")
                        }
                    }
                    actions()
                },
            )
        },
        bottomBar = { ElawsBottomBar(currentRoute, onNavigate) },
        snackbarHost = snackbarHost,
        content = content,
    )
}
