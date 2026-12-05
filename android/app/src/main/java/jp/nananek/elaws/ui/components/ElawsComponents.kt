package jp.nananek.elaws.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsBg
import jp.nananek.elaws.ui.theme.ElawsBorder
import jp.nananek.elaws.ui.theme.ElawsDanger
import jp.nananek.elaws.ui.theme.ElawsDangerSoft
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurface
import jp.nananek.elaws.ui.theme.HighlightKind
import jp.nananek.elaws.ui.theme.HighlightStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ElawsTopAppBar(
    title: String,
    onBack: (() -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "戻る",
                    )
                }
            } else if (onMenu != null) {
                IconButton(onClick = onMenu) {
                    Icon(Icons.Outlined.Menu, contentDescription = "メニュー")
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = ElawsBg,
            titleContentColor = ElawsInk,
            navigationIconContentColor = ElawsMuted,
            actionIconContentColor = ElawsMuted,
        ),
    )
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = ElawsAccent,
            contentColor = Color.White,
            disabledContainerColor = ElawsAccentSoft,
            disabledContentColor = ElawsMuted,
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, ElawsBorder),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = ElawsSurface,
            contentColor = ElawsInk,
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun ElawsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    isError: Boolean = false,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions =
        androidx.compose.foundation.text.KeyboardOptions.Default,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = singleLine,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ElawsAccent,
            unfocusedBorderColor = ElawsBorder,
            focusedLabelColor = ElawsAccent,
            cursorColor = ElawsAccent,
            focusedContainerColor = ElawsSurface,
            unfocusedContainerColor = ElawsSurface,
            errorBorderColor = ElawsDanger,
        ),
    )
}

@Composable
fun ElawsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        shape = RoundedCornerShape(8.dp),
        color = ElawsSurface,
        border = BorderStroke(1.dp, ElawsBorder),
    ) {
        Box(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
fun ErrorBanner(message: String, onRetry: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(ElawsDangerSoft)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            color = ElawsDanger,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (onRetry != null) {
            TextButton(onClick = onRetry) {
                Text("再試行", color = ElawsDanger, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier, label: String? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = ElawsAccent, strokeWidth = 2.dp)
        if (label != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = ElawsMuted,
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ElawsAccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = ElawsAccent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = ElawsInk)
        Spacer(Modifier.height(4.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = ElawsMuted,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PrimaryButton(actionLabel, onAction)
        }
    }
}

@Composable
fun StyleChip(style: HighlightStyle, selected: Boolean = false, onClick: () -> Unit) {
    val border = if (selected) ElawsAccent else ElawsBorder
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ElawsSurface)
            .semantics {
                contentDescription = "${if (style.kind == HighlightKind.Marker) "マーカー" else "下線"} ${style.label}"
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            shape = RoundedCornerShape(6.dp),
            color = if (style.kind == HighlightKind.Underline) ElawsSurface else style.color,
            border = BorderStroke(if (selected) 2.dp else 1.dp, border),
        ) {
            if (style.kind == HighlightKind.Underline) {
                Box(contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .background(style.color),
                    )
                }
            }
        }
    }
}

@Composable
fun ElawsBottomBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
) {
    NavigationBar(
        containerColor = ElawsSurface,
        tonalElevation = 0.dp,
    ) {
        BottomItem("home", "法令", Icons.Outlined.MenuBook, currentRoute, onNavigate)
        BottomItem("search", "横断検索", Icons.Outlined.Search, currentRoute, onNavigate)
        BottomItem("bookmarks", "しおり", Icons.Outlined.BookmarkBorder, currentRoute, onNavigate)
        BottomItem("tags", "タグ", Icons.Outlined.Label, currentRoute, onNavigate)
        BottomItem("settings", "設定", Icons.Outlined.Settings, currentRoute, onNavigate)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BottomItem(
    route: String,
    label: String,
    icon: ImageVector,
    currentRoute: String,
    onNavigate: (String) -> Unit,
) {
    NavigationBarItem(
        selected = currentRoute == route,
        onClick = { onNavigate(route) },
        icon = {
            Icon(
                icon,
                contentDescription = if (route == "bookmarks") "ブックマーク" else label,
            )
        },
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = ElawsAccent,
            selectedTextColor = ElawsAccent,
            indicatorColor = ElawsAccentSoft,
            unselectedIconColor = ElawsMuted,
            unselectedTextColor = ElawsMuted,
        ),
    )
}
