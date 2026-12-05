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
import androidx.compose.foundation.layout.width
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
 * 数字を入力したあと、右側の「次へ」を押すと の → 項 → 号 の順に進む。
 * ボタンには次に進む先（「の」「項」「号」）を表示するので、`+` と `.` の
 * どちらを押すか迷わない。条文の構造に応じて不要な欄は自動で飛ばす。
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

    fun hasMultipleParagraphs(): Boolean {
        val key = articleKey() ?: return false
        val prefix = Regex.escape("条$key/項")
        return documentAnchors.any { anchor ->
            val match = Regex("""^${prefix}(\d+)$""").find(anchor) ?: return@any false
            (match.groupValues[1].toIntOrNull() ?: 0) > 1
        }
    }

    fun hasItems(): Boolean {
        val key = articleKey() ?: return false
        val p = paragraph.toIntOrNull() ?: return false
        return documentAnchors.any { it.startsWith("条$key/項$p/号") }
    }

    fun nextField(from: JumpField): JumpField? {
        if (article.toIntOrNull() == null) return null
        return when (from) {
            JumpField.Article -> when {
                hasSubArticle() -> JumpField.Of
                hasMultipleParagraphs() -> JumpField.Paragraph
                else -> null
            }
            JumpField.Of -> if (hasMultipleParagraphs()) JumpField.Paragraph else null
            JumpField.Paragraph -> if (hasItems()) JumpField.Item else null
            JumpField.Item -> null
        }
    }

    fun appendDigit(digit: String) {
        if (value(active).length >= 4) return
        setValue(active, value(active) + digit)
    }

    fun backspace() {
        val current = value(active)
        if (current.isNotEmpty()) {
            setValue(active, current.dropLast(1))
            return
        }
        active = when (active) {
            JumpField.Article -> JumpField.Article
            JumpField.Of -> JumpField.Article
            JumpField.Paragraph -> JumpField.Of
            JumpField.Item -> JumpField.Paragraph
        }
    }

    fun advance() {
        if (value(active).isEmpty()) return
        nextField(active)?.let { active = it }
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

    val next = nextField(active)
    val nextLabel = next?.label
    val advanceEnabled = next != null && value(active).isNotEmpty()
    val moveEnabled = article.isNotEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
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
                            modifier = Modifier.width(44.dp),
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
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DigitKey("7", Modifier.weight(1f)) { appendDigit("7") }
                                DigitKey("8", Modifier.weight(1f)) { appendDigit("8") }
                                DigitKey("9", Modifier.weight(1f)) { appendDigit("9") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DigitKey("4", Modifier.weight(1f)) { appendDigit("4") }
                                DigitKey("5", Modifier.weight(1f)) { appendDigit("5") }
                                DigitKey("6", Modifier.weight(1f)) { appendDigit("6") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DigitKey("1", Modifier.weight(1f)) { appendDigit("1") }
                                DigitKey("2", Modifier.weight(1f)) { appendDigit("2") }
                                DigitKey("3", Modifier.weight(1f)) { appendDigit("3") }
                            }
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
                        }
                        Column(
                            modifier = Modifier.width(100.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            KeyButton(
                                modifier = Modifier.fillMaxWidth(),
                                height = 112.dp,
                                enabled = advanceEnabled,
                                onClick = ::advance,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        "次へ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (advanceEnabled) ElawsMuted else ElawsMuted.copy(alpha = 0.4f),
                                    )
                                    Text(
                                        nextLabel ?: "—",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (advanceEnabled) ElawsAccent else ElawsMuted.copy(alpha = 0.4f),
                                    )
                                }
                            }
                            KeyButton(
                                modifier = Modifier.fillMaxWidth(),
                                height = 112.dp,
                                enabled = moveEnabled,
                                emphasis = true,
                                onClick = ::submit,
                            ) {
                                Text(
                                    "移動",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (moveEnabled) Color.White else Color.White.copy(alpha = 0.6f),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "数字を入れて「次へ」を押すと、の・項・号に進みます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElawsMuted,
                    )
                }
            }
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
