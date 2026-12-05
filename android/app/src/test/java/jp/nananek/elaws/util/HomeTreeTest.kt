package jp.nananek.elaws.util

import jp.nananek.elaws.data.DownloadedLaw
import jp.nananek.elaws.data.Folder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTreeTest {
    private fun law(uuid: String, title: String, filepath: String) = DownloadedLaw(
        uuid = uuid,
        lawNum = "号",
        lawTitle = title,
        filename = "f_$uuid.docx",
        filepath = filepath,
    )

    @Test
    fun nestsFoldersAndKeepsLawsInTheirPath() {
        val folders = listOf(
            Folder(uuid = "a", title = "民法", path = "/a/"),
            Folder(uuid = "b", title = "親族", parentUuid = "a", path = "/a/b/"),
        )
        val laws = listOf(
            law("1", "民法", "/a/"),
            law("2", "親族法", "/a/b/"),
        )
        val tree = buildHomeTree(folders, laws)
        assertEquals("/", tree.path)
        assertEquals(1, tree.children.size)
        val nodeA = tree.children.first()
        assertEquals("民法", nodeA.folder?.title)
        assertEquals(listOf("民法"), nodeA.laws.map { it.lawTitle })
        assertEquals("親族", nodeA.children.first().folder?.title)
    }

    @Test
    fun lawsOutsideKnownFoldersBecomeUncategorized() {
        val folders = listOf(Folder(uuid = "a", title = "民法", path = "/a/"))
        val laws = listOf(law("1", "民法", "/a/"), law("2", "迷子", "/missing/"))
        val tree = buildHomeTree(folders, laws)
        val uncategorized = tree.children.firstOrNull { it.synthetic }
        assertTrue(uncategorized != null)
        assertEquals(UNCATEGORIZED_FOLDER, uncategorized!!.path)
        assertEquals(listOf("迷子"), uncategorized.laws.map { it.lawTitle })
    }

    @Test
    fun rootLawsStayAtRootAndBlankFilepathIsRoot() {
        val tree = buildHomeTree(emptyList(), listOf(law("1", "ルート法", "")))
        assertEquals(listOf("ルート法"), tree.laws.map { it.lawTitle })
        assertTrue(tree.children.none { it.synthetic })
    }

    @Test
    fun findNodeAndAncestorsFollowThePath() {
        val folders = listOf(
            Folder(uuid = "a", title = "民法", path = "/a/"),
            Folder(uuid = "b", title = "親族", parentUuid = "a", path = "/a/b/"),
        )
        val tree = buildHomeTree(folders, emptyList())
        assertEquals("a", findHomeNode(tree, "/a/")?.folder?.uuid)
        assertEquals(listOf("/", "/a/", "/a/b/"), homeAncestors(tree, "/a/b/").map { it.path })
    }

    @Test
    fun flattenHonoursCollapsedFolders() {
        val folders = listOf(Folder(uuid = "a", title = "民法", path = "/a/"))
        val laws = listOf(law("1", "民法", "/a/"))
        val tree = buildHomeTree(folders, laws)

        val expanded = flattenHomeTree(tree, setOf("/", "/a/"))
        assertTrue(expanded.any { it is HomeTreeRow.FolderRow && it.node.path == "/a/" })
        assertTrue(expanded.any { it is HomeTreeRow.LawRow && it.law.uuid == "1" })

        val collapsed = flattenHomeTree(tree, setOf("/"))
        assertTrue(collapsed.none { it is HomeTreeRow.LawRow })
        assertTrue(collapsed.any { it is HomeTreeRow.FolderRow && it.node.path == "/a/" })
    }
}
