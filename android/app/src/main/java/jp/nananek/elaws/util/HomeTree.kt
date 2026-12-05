package jp.nananek.elaws.util

import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.Folder

/** 未分類フォルダを表す合成 uuid。実フォルダとは衝突しない値を使う。 */
const val UNCATEGORIZED_FOLDER = "__uncategorized__"

data class HomeFolderNode(
    val folder: Folder?,
    val synthetic: Boolean,
    val path: String,
    val depth: Int,
    val children: List<HomeFolderNode>,
    val laws: List<DownloadedLaw>,
)

sealed interface HomeTreeRow {
    data class FolderRow(
        val node: HomeFolderNode,
        val expanded: Boolean,
        val hasChildren: Boolean,
    ) : HomeTreeRow

    data class LawRow(
        val law: DownloadedLaw,
        val depth: Int,
    ) : HomeTreeRow
}

private fun normalizePath(path: String?): String {
    val trimmed = path?.trim().orEmpty().trim('/')
    return if (trimmed.isEmpty()) "/" else "/$trimmed/"
}

/**
 * Web の FolderTree と同じ規則でフォルダと法令を木構造にまとめる。
 * 実フォルダの path に属さない法令は「未分類」に寄せる。
 */
fun buildHomeTree(
    folders: List<Folder>,
    laws: List<DownloadedLaw>,
): HomeFolderNode {
    val byParent = folders.groupBy { it.parentUuid }
    val byPath = laws.groupBy { normalizePath(it.filepath) }
    val covered = mutableSetOf("/")

    fun make(folder: Folder?, depth: Int): HomeFolderNode {
        val path = normalizePath(folder?.path)
        covered.add(path)
        val children = (byParent[folder?.uuid] ?: emptyList())
            .sortedWith(compareBy({ it.order }, { it.title }))
            .map { make(it, depth + 1) }
        val nodeLaws = (byPath[path] ?: emptyList()).sortedBy { it.lawTitle }
        return HomeFolderNode(
            folder = folder,
            synthetic = false,
            path = path,
            depth = depth,
            children = children,
            laws = nodeLaws,
        )
    }

    val root = make(null, 0)
    val orphans = byPath
        .filterKeys { it !in covered }
        .values
        .flatten()
        .sortedBy { it.lawTitle }
    if (orphans.isEmpty()) return root
    val uncategorized = HomeFolderNode(
        folder = Folder(uuid = UNCATEGORIZED_FOLDER, title = "未分類", path = UNCATEGORIZED_FOLDER),
        synthetic = true,
        path = UNCATEGORIZED_FOLDER,
        depth = 1,
        children = emptyList(),
        laws = orphans,
    )
    return root.copy(children = root.children + uncategorized)
}

/**
 * 展開状態に従って木を 1 本のリストへ平坦化する。LazyColumn 用。
 */
fun flattenHomeTree(
    node: HomeFolderNode,
    expanded: Set<String>,
): List<HomeTreeRow> {
    val out = mutableListOf<HomeTreeRow>()
    fun visit(current: HomeFolderNode) {
        val isExpanded = current.path in expanded
        out += HomeTreeRow.FolderRow(
            node = current,
            expanded = isExpanded,
            hasChildren = current.children.isNotEmpty() || current.laws.isNotEmpty(),
        )
        if (!isExpanded) return
        for (law in current.laws) {
            out += HomeTreeRow.LawRow(law = law, depth = current.depth + 1)
        }
        for (child in current.children) visit(child)
    }
    visit(node)
    return out
}

/** 指定 path のノードを探す。見つからなければ null。 */
fun findHomeNode(root: HomeFolderNode, path: String): HomeFolderNode? {
    if (root.path == path) return root
    for (child in root.children) {
        findHomeNode(child, path)?.let { return it }
    }
    return null
}

/** ルートから指定 path までの祖先を並べる。パンくず用。 */
fun homeAncestors(root: HomeFolderNode, path: String): List<HomeFolderNode> {
    if (root.path == path) return listOf(root)
    for (child in root.children) {
        val found = homeAncestors(child, path)
        if (found.isNotEmpty()) return listOf(root) + found
    }
    return emptyList()
}
