package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import jp.nananek.elaws.BuildConfig
import jp.nananek.elaws.data.Session
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.SecondaryButton
import jp.nananek.elaws.ui.theme.ElawsMuted

@Composable
fun SettingsScreen(
    session: Session,
    onNavigate: (String) -> Unit,
    onLogout: () -> Unit,
) {
    TopLevelScaffold(
        currentRoute = "settings",
        title = "設定",
        onNavigate = onNavigate,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ElawsCard {
                Column {
                    Text("アカウント", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LabelValue("ユーザー名", session.username)
                    Spacer(Modifier.height(8.dp))
                    LabelValue("サーバー", session.serverUrl)
                    Spacer(Modifier.height(16.dp))
                    SecondaryButton(
                        text = "ログアウト",
                        onClick = onLogout,
                        icon = Icons.Outlined.Logout,
                    )
                }
            }

            ElawsCard {
                Column {
                    Text("このアプリについて", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LabelValue("バージョン", BuildConfig.VERSION_NAME)
                    Spacer(Modifier.height(8.dp))
                    LabelValue("API", "/api/v1")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "elaws-viewer は個人用の法令ビューアです。Web と同じ配色・余白・文字組みを使っています。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElawsMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun LabelValue(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = ElawsMuted,
            modifier = Modifier.width(96.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
