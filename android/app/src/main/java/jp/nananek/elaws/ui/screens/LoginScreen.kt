package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import jp.nananek.elaws.BuildConfig
import jp.nananek.elaws.ui.components.ElawsCard
import jp.nananek.elaws.ui.components.ElawsTextField
import jp.nananek.elaws.ui.components.ErrorBanner
import jp.nananek.elaws.ui.components.PrimaryButton
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.viewmodel.AuthUiState

@Composable
fun LoginScreen(
    state: AuthUiState,
    onLogin: (serverUrl: String, username: String, password: String) -> Unit,
) {
    var serverUrl by rememberSaveable { mutableStateOf(BuildConfig.DEFAULT_SERVER_URL) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    val loading = state is AuthUiState.Loading
    val error = (state as? AuthUiState.LoggedOut)?.error

    Surface(modifier = Modifier.fillMaxSize(), color = ElawsBg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = ElawsAccent,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Text("elaws-viewer", style = MaterialTheme.typography.displaySmall, color = ElawsInk)
            Spacer(Modifier.height(8.dp))
            Text(
                "法令を読むための個人用ビューア",
                style = MaterialTheme.typography.bodyLarge,
                color = ElawsMuted,
            )
            Spacer(Modifier.height(28.dp))

            ElawsCard {
                Column(Modifier.fillMaxWidth()) {
                    Text("ログイン", style = MaterialTheme.typography.titleLarge, color = ElawsInk)
                    Spacer(Modifier.height(16.dp))
                    ElawsTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = "サーバー URL",
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    Spacer(Modifier.height(12.dp))
                    ElawsTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = "ユーザー名",
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    Spacer(Modifier.height(12.dp))
                    ElawsTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "パスワード",
                        visualTransformation = if (showPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showPassword) "パスワードを隠す" else "パスワードを表示",
                                )
                            }
                        },
                    )
                    if (error != null) {
                        Spacer(Modifier.height(12.dp))
                        ErrorBanner(error)
                    }
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton(
                        text = if (loading) "確認中…" else "ログイン",
                        onClick = {
                            if (!loading) onLogin(serverUrl, username, password)
                        },
                        enabled = !loading && username.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                "認証情報はサーバーの .env で管理されます。",
                style = MaterialTheme.typography.bodyMedium,
                color = ElawsMuted,
            )
        }
    }
}
