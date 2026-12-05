package jp.nananek.elaws.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsBorder
import jp.nananek.elaws.ui.theme.ElawsInk
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurface

private enum class JumpField(val label: String) {
    Article("条"),
    Of("の"),
    Paragraph("項"),
    Item("号"),
}

/**
 * 条文番号のテンキー。
 *
 * 「条」「の」「項」「号」のボタンで入力する欄を明示的に選ぶ。押せる欄は
 * 黒、押せない欄はグレーで表示する。`899条2項` と `899条の2 2項` の
 * どちらも、条のあと「項」を直接選ぶか「の」を選ぶかで入力できる。
 */
@Composable
fun AnchorJumpDialog(
    documentAnchors: Set<String>,
    onDismiss: () -> Unit,
    onJump: (String) -> Unit,
    onNotFound: () -> Unit,
) {
    var article by remember { mutableStateOf("") }
    var of by remember { mutableStateOf("") }
    var paragraph by remember { mutableStateOf("") }
    var item by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(JumpField.Article) }

    fun value(field: JumpField): String = when (field) {
        JumpField.Article -> article
        JumpField.Of -> of
        JumpField.Paragraph -> paragraph
        JumpField.Item -> item
    }

    fun setValue(field: JumpField, value: String) {
        when (field) {
            JumpField.Article -> article = value
            JumpField.Of -> of = value
            JumpField.Paragraph -> paragraph = value
            JumpField.Item -> item = value
        }
    }

    fun articleKey(): String? {
        val n = article.toIntOrNull() ?: return null
        val sub = of.toIntOrNull()
        return if (sub != null) "${n}_$sub" else "$n"
    }

    fun hasSubArticle(): Boolean {
        val n = article.toIntOrNull() ?: return false
        return documentAnchors.any { anchor ->
            Regex("""^条${n}_\d+(/|$)""").containsMatchIn(anchor)
        }
    }

    fun hasParagraphs(): Boolean {
        val key = articleKey() ?: return false
        val prefix = Regex.escape("条$key/項")
        return documentAnchors.any { anchor ->
            Regex("""^${prefix}\d+$""").containsMatchIn(anchor)
        }
    }

    fun hasItems(): Boolean {
        val key = articleKey() ?: return false
        val p = paragraph.toIntOrNull() ?: return false
        return documentAnchors.any { it.startsWith("条$key/項$p/号") }
    }

    fun appendDigit(digit: String) {
        if (value(active).length >= 4) return
        setValue(active, value(active) + digit)
    }

    fun backspace() {
        val current = value(active)
        if (current.isNotEmpty()) {
            setValue(active, current.dropLast(1))
        }
    }

    fun submit() {
        val n = article.toIntOrNull()
        if (n == null) {
            onNotFound()
            return
        }
        val key = articleKey() ?: return
        val articleAnchor = "条$key"
        val paragraphAnchor = paragraph.toIntOrNull()?.let { "$articleAnchor/項$it" }
        val itemAnchor = item.toIntOrNull()?.let { p ->
            paragraphAnchor?.let { "$it/号$p" }
        }
        val candidates = buildList {
            itemAnchor?.let { add(it) }
            paragraphAnchor?.let { add(it) }
            add(articleAnchor)
        }
        candidates.firstOrNull { it in documentAnchors }?.let(onJump) ?: onNotFound()
    }

    val hasArticle = article.toIntOrNull() != null
    val ofEnabled = hasArticle && hasSubArticle()
    val paragraphEnabled = hasArticle && hasParagraphs()
    val itemEnabled = hasArticle && paragraph.toIntOrNull() != null && hasItems()
    val moveEnabled = article.isNotEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp),
                shape = RoundedCornerShape(16.dp),
                color = ElawsSurface,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "条文ジャンプ",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        KeyButton(
                            modifier = Modifier.widthIn(min = 44.dp),
                            onClick = onDismiss,
                        ) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "閉じる",
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    NaturalJumpLabel(
                        article = article,
                        of = of,
                        paragraph = paragraph,
                        item = item,
                        active = active,
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        JumpFieldButton(
                            label = JumpField.Article.label,
                            enabled = true,
                            selected = active == JumpField.Article,
                            modifier = Modifier.weight(1f),
                            onClick = { active = JumpField.Article },
                        )
                        JumpFieldButton(
                            label = JumpField.Of.label,
                            enabled = ofEnabled,
                            selected = active == JumpField.Of,
                            modifier = Modifier.weight(1f),
                            onClick = { active = JumpField.Of },
                        )
                        JumpFieldButton(
                            label = JumpField.Paragraph.label,
                            enabled = paragraphEnabled,
                            selected = active == JumpField.Paragraph,
                            modifier = Modifier.weight(1f),
                            onClick = { active = JumpField.Paragraph },
                        )
                        JumpFieldButton(
                            label = JumpField.Item.label,
                            enabled = itemEnabled,
                            selected = active == JumpField.Item,
                            modifier = Modifier.weight(1f),
                            onClick = { active = JumpField.Item },
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DigitKey("7", Modifier.weight(1f)) { appendDigit("7") }
                        DigitKey("8", Modifier.weight(1f)) { appendDigit("8") }
                        DigitKey("9", Modifier.weight(1f)) { appendDigit("9") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DigitKey("4", Modifier.weight(1f)) { appendDigit("4") }
                        DigitKey("5", Modifier.weight(1f)) { appendDigit("5") }
                        DigitKey("6", Modifier.weight(1f)) { appendDigit("6") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DigitKey("1", Modifier.weight(1f)) { appendDigit("1") }
                        DigitKey("2", Modifier.weight(1f)) { appendDigit("2") }
                        DigitKey("3", Modifier.weight(1f)) { appendDigit("3") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DigitKey("0", Modifier.weight(2f)) { appendDigit("0") }
                        KeyButton(modifier = Modifier.weight(1f), onClick = ::backspace) {
                            Icon(
                                Icons.Outlined.Backspace,
                                contentDescription = "一文字削除",
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    KeyButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = moveEnabled,
                        emphasis = true,
                        height = 48.dp,
                        onClick = ::submit,
                    ) {
                        Text(
                            "移動",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (moveEnabled) Color.White else Color.White.copy(alpha = 0.6f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "「条」「の」「項」「号」で入力する欄を選べます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElawsMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun JumpFieldButton(
    label: String,
    enabled: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(44.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) ElawsAccentSoft else ElawsSurface,
        border = BorderStroke(
            1.dp,
            if (selected) ElawsAccent else ElawsBorder,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (enabled) ElawsInk else ElawsMuted.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun NaturalJumpLabel(
    article: String,
    of: String,
    paragraph: String,
    item: String,
    active: JumpField,
) {
    val activeStyle = SpanStyle(
        color = ElawsAccent,
        fontWeight = FontWeight.Bold,
        textDecoration = TextDecoration.Underline,
    )
    val label = buildAnnotatedString {
        append("第")
        withStyle(if (active == JumpField.Article) activeStyle else SpanStyle()) {
            append(article.ifEmpty { if (active == JumpField.Article) "_" else "" })
        }
        append("条")
        if (active == JumpField.Of || of.isNotEmpty()) {
            append("の")
            withStyle(if (active == JumpField.Of) activeStyle else SpanStyle()) {
                append(of.ifEmpty { if (active == JumpField.Of) "_" else "" })
            }
        }
        if (active == JumpField.Paragraph || paragraph.isNotEmpty()) {
            append(" 第")
            withStyle(if (active == JumpField.Paragraph) activeStyle else SpanStyle()) {
                append(paragraph.ifEmpty { if (active == JumpField.Paragraph) "_" else "" })
            }
            append("項")
        }
        if (active == JumpField.Item || item.isNotEmpty()) {
            append(" 第")
            withStyle(if (active == JumpField.Item) activeStyle else SpanStyle()) {
                append(item.ifEmpty { if (active == JumpField.Item) "_" else "" })
            }
            append("号")
        }
    }
    Text(
        label,
        style = MaterialTheme.typography.headlineSmall,
        color = ElawsInk,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun DigitKey(
    digit: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    KeyButton(modifier = modifier, onClick = onClick) {
        Text(
            digit,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun KeyButton(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emphasis: Boolean = false,
    height: Dp = 52.dp,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (emphasis) ElawsAccent else ElawsSurface,
        border = if (emphasis) null else BorderStroke(1.dp, ElawsBorder),
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}
