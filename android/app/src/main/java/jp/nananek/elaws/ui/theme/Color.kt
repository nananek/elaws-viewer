package jp.nananek.elaws.ui.theme

import androidx.compose.ui.graphics.Color
import jp.nananek.elaws.util.RevisionStatus

val ElawsBg = Color(0xFFF7F4EE)
val ElawsSurface = Color(0xFFFFFFFF)
val ElawsSurfaceMuted = Color(0xFFF1ECE2)
val ElawsInk = Color(0xFF1F1D1A)
val ElawsMuted = Color(0xFF5F5A52)
val ElawsBorder = Color(0xFFDDD5C8)
val ElawsAccent = Color(0xFF2F5D50)
val ElawsAccentStrong = Color(0xFF244A40)
val ElawsAccentSoft = Color(0xFFE6EFEB)
val ElawsDanger = Color(0xFFA13D32)
val ElawsDangerSoft = Color(0xFFF7E8E5)

enum class HighlightKind { Marker, Underline }

data class HighlightStyle(
    val style: Int,
    val label: String,
    val color: Color,
    val kind: HighlightKind,
)

val VisualStyles: List<HighlightStyle> = listOf(
    HighlightStyle(0, "黄", Color(0xFFF5EA84), HighlightKind.Marker),
    HighlightStyle(1, "緑", Color(0xFFCDED83), HighlightKind.Marker),
    HighlightStyle(2, "青", Color(0xFFB5D3EB), HighlightKind.Marker),
    HighlightStyle(3, "赤", Color(0xFFEAADBC), HighlightKind.Marker),
    HighlightStyle(4, "紫", Color(0xFFCDB0E9), HighlightKind.Marker),
    HighlightStyle(11, "オレンジ", Color(0xFFEFC07B), HighlightKind.Marker),
    HighlightStyle(104, "暗記隠し", Color(0xFFB4B2AF), HighlightKind.Marker),
    HighlightStyle(5, "赤", Color(0xFFC34235), HighlightKind.Underline),
    HighlightStyle(6, "青", Color(0xFF2036B9), HighlightKind.Underline),
    HighlightStyle(7, "緑", Color(0xFF71954E), HighlightKind.Underline),
    HighlightStyle(8, "黄", Color(0xFFE1CD6E), HighlightKind.Underline),
    HighlightStyle(9, "紫", Color(0xFFC761D1), HighlightKind.Underline),
    HighlightStyle(10, "オレンジ", Color(0xFFD79553), HighlightKind.Underline),
    HighlightStyle(12, "グレー", Color(0xFFE6E6DB), HighlightKind.Underline),
)

fun styleFor(style: Int): HighlightStyle? = VisualStyles.firstOrNull { it.style == style }

val RevisionStyles: Map<RevisionStatus, Pair<Color, Color>> = mapOf(
    RevisionStatus.Current to (ElawsAccentSoft to ElawsAccentStrong),
    RevisionStatus.Past to (ElawsSurfaceMuted to ElawsMuted),
    RevisionStatus.Future to (Color(0xFFFBF1DC) to Color(0xFF6B4D13)),
)

fun tagColor(colorType: Int): Color = when (colorType) {
    0 -> Color(0xFFF5EA84)
    1 -> Color(0xFFCDED83)
    2 -> Color(0xFFB5D3EB)
    3 -> Color(0xFFEAADBC)
    4 -> Color(0xFFCDB0E9)
    5 -> Color(0xFFEFC07B)
    6 -> Color(0xFF9AA0A6)
    else -> Color(0xFFB4B2AF)
}
