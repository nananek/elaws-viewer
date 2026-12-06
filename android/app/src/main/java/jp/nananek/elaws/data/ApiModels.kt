package jp.nananek.elaws.data

import kotlinx.serialization.Serializable

@Serializable
data class LawNode(
    val anchor: String,
    val row: Int = 0,
    val kind: String,
    val text: String = "",
    val children: List<LawNode> = emptyList(),
)

@Serializable
data class LawBody(
    val lawId: String,
    val lawNum: String,
    val lawTitle: String,
    val enforcementDate: String? = null,
    val nodeCount: Int = 0,
    val nodes: List<LawNode> = emptyList(),
)

@Serializable
data class DownloadedLaw(
    val uuid: String,
    val lawNum: String,
    val lawTitle: String,
    val lawEdition: String = "",
    val lawNo: String = "",
    val filename: String,
    val autoLatest: Boolean = false,
    val filepath: String = "/",
    val order: Int = 0,
    val title: String = "",
    val addedDate: String? = null,
    val mishikoLawNum: String = "",
    val isDeleted: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class LawsResponse(
    val count: Int = 0,
    val laws: List<DownloadedLaw> = emptyList(),
)

@Serializable
data class SelectionObject(
    val uuid: String,
    val lawNo: String,
    val style: Int,
    val row: Int = 0,
    val startIndexInRow: Int = 0,
    val startAnchor: String,
    val endAnchor: String,
    val startString: String,
    val startStringOccurrenceIndex: Int = 0,
    val endString: String? = null,
    val notes: String? = null,
    val embeddedObjectTextRep: String? = null,
    val hasEmbeddedObject: Boolean = false,
    val hasAttributedString: Boolean = false,
    val isDeleted: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class SelectionsResponse(
    val lawNum: String? = null,
    val count: Int = 0,
    val selections: List<SelectionObject> = emptyList(),
)

@Serializable
data class SelectionCreateRequest(
    val lawNo: String,
    val style: Int,
    val row: Int,
    val startIndexInRow: Int,
    val startAnchor: String,
    val endAnchor: String,
    val startString: String,
    val startStringOccurrenceIndex: Int = 0,
    val endString: String? = null,
    val notes: String? = null,
)

@Serializable
data class PatchSelectionRequest(
    val notes: String? = null,
    val style: Int? = null,
)

@Serializable
data class Bookmark(
    val uuid: String,
    val lawNo: String,
    val filepath: String = "/",
    val anchor: String,
    val row: Int = 0,
    val title: String,
    val notes: String? = null,
    val order: Int = 0,
    val isDeleted: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class BookmarksResponse(
    val count: Int = 0,
    val bookmarks: List<Bookmark> = emptyList(),
)

@Serializable
data class BookmarkCreateRequest(
    val lawNo: String,
    val anchor: String,
    val title: String,
    val row: Int? = null,
    val notes: String? = null,
    val filepath: String? = null,
    val order: Int? = null,
)

@Serializable
data class TagEntity(
    val tagNumber: Int,
    val order: Int = 0,
    val title: String,
    val colorType: Int = 0,
    val isDeleted: Boolean = false,
)

@Serializable
data class Tag(
    val uuid: String,
    val lawNo: String,
    val anchor: String,
    val tagNumber: Int,
    val isDeleted: Boolean = false,
)

@Serializable
data class TagsResponse(
    val tagEntities: List<TagEntity> = emptyList(),
    val tags: List<Tag>? = null,
)

@Serializable
data class Folder(
    val uuid: String,
    val title: String,
    val parentUuid: String? = null,
    val order: Int = 0,
    val path: String = "",
    val filepath: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class FoldersResponse(
    val count: Int = 0,
    val folders: List<Folder> = emptyList(),
)

@Serializable
data class FolderCreateRequest(
    val title: String,
    val parentUuid: String? = null,
    val order: Int? = null,
)

@Serializable
data class FolderCreateResponse(
    val folder: Folder,
)

@Serializable
data class FolderRenameRequest(
    val title: String,
)

@Serializable
data class SetLawFolderRequest(
    val path: String,
)

@Serializable
data class TagPatchRequest(
    val title: String,
)

@Serializable
data class TagCreateRequest(
    val lawNo: String,
    val anchor: String,
    val tagNumber: Int,
)

@Serializable
data class UserTab(
    val lawId: String,
    val title: String,
)

@Serializable
data class TabsResponse(
    val tabs: List<UserTab> = emptyList(),
)

@Serializable
data class PutTabsRequest(
    val tabs: List<UserTab>,
)

@Serializable
data class RoppoItem(
    val uuid: String = "",
    val lawTitle: String,
    val lawId: String? = null,
    val autoLatest: Boolean = false,
    val order: Int = 0,
)

@Serializable
data class RoppoGroup(
    val uuid: String = "",
    val title: String,
    val order: Int = 0,
    val items: List<RoppoItem> = emptyList(),
)

@Serializable
data class RoppoSet(
    val uuid: String,
    val slug: String = "",
    val name: String,
    val builtin: Boolean = false,
    val readOnly: Boolean = false,
    val order: Int = 0,
    val groups: List<RoppoGroup> = emptyList(),
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class RoppoSetsResponse(
    val count: Int = 0,
    val sets: List<RoppoSet> = emptyList(),
)

@Serializable
data class RoppoSetResponse(
    val set: RoppoSet,
)

@Serializable
data class RoppoItemInput(
    val lawTitle: String,
    val lawId: String? = null,
    val autoLatest: Boolean = false,
)

@Serializable
data class RoppoGroupInput(
    val title: String,
    val items: List<RoppoItemInput> = emptyList(),
)

@Serializable
data class RoppoSetInput(
    val name: String,
    val groups: List<RoppoGroupInput> = emptyList(),
)

@Serializable
data class BuiltinRoppoSetInput(
    val slug: String,
    val name: String,
    val order: Int = 0,
    val groups: List<RoppoGroupInput> = emptyList(),
)

@Serializable
data class EnsureRoppoSetsRequest(
    val sets: List<BuiltinRoppoSetInput>,
)

@Serializable
data class CreateRoppoSetRequest(
    val name: String,
)

@Serializable
data class SearchHit(
    val lawId: String,
    val lawTitle: String,
    val anchor: String,
    val row: Int = 0,
    val snippet: String = "",
)

@Serializable
data class SearchResponse(
    val q: String = "",
    val count: Int = 0,
    val hits: List<SearchHit> = emptyList(),
)

@Serializable
data class EgovLawInfo(
    val law_id: String,
    val law_num: String,
)

@Serializable
data class EgovRevisionInfo(
    val law_title: String,
    val law_revision_id: String,
    val amendment_enforcement_date: String? = null,
    val current_revision_status: String? = null,
)

@Serializable
data class EgovLawItem(
    val law_info: EgovLawInfo,
    val revision_info: EgovRevisionInfo,
)

@Serializable
data class EgovLawList(
    val total_count: Int = 0,
    val count: Int = 0,
    val next_offset: Int = 0,
    val laws: List<EgovLawItem> = emptyList(),
)

@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
)

@Serializable
data class UserInfo(
    val username: String,
)

@Serializable
data class LoginResponse(
    val token: String,
    val tokenType: String = "Bearer",
    val expiresAt: String = "",
    val user: UserInfo,
)

@Serializable
data class MeResponse(
    val user: UserInfo,
    val authDisabled: Boolean = false,
)

@Serializable
data class DownloadResponse(
    val lawId: String,
    val lawNum: String,
    val lawTitle: String,
    val nodes: Int = 0,
    val uuid: String = "",
    val temporary: Boolean = false,
)

@Serializable
data class UuidResponse(
    val uuid: String,
)

@Serializable
data class OkResponse(
    val ok: Boolean = true,
)

@Serializable
data class ErrorResponse(
    val error: String? = null,
    val code: String? = null,
)

@Serializable
data class MergeBucket(
    val created: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
)

@Serializable
data class MergeCount(
    val updated: Int = 0,
)

@Serializable
data class MergeStats(
    val selections: MergeBucket = MergeBucket(),
    val bookmarks: MergeBucket = MergeBucket(),
    val tags: MergeBucket = MergeBucket(),
    val tagEntities: MergeCount = MergeCount(),
    val downloads: MergeBucket = MergeBucket(),
    val organizables: MergeBucket = MergeBucket(),
    val tabs: MergeCount = MergeCount(),
    val errors: List<String> = emptyList(),
)

@Serializable
data class ImportResponse(
    val ok: Boolean = true,
    val stats: MergeStats? = null,
)

@Serializable
data class BackupResponse(
    val ok: Boolean = true,
    val path: String = "",
)
