package jp.nananek.elaws.util

data class LawSelectionRange(
    val startAnchor: String,
    val endAnchor: String,
    val row: Int,
    val startIndexInRow: Int,
    val startString: String,
    val endString: String?,
    val startStringOccurrenceIndex: Int,
)

enum class LawSelectionAction { Highlight, Bookmark, Tag }

data class LawBookmarkTarget(
    val anchor: String,
    val row: Int,
    val title: String,
)
