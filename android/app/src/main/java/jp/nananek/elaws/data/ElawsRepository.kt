package jp.nananek.elaws.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import retrofit2.HttpException
import java.io.IOException

class ElawsRepository(
    private val sessionStore: SessionStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    @Volatile
    private var cachedSession: Session? = null
    private var cachedApi: Pair<Session, ElawsApi>? = null

    // 本文は 1MB を超えることがあり、JSON の再パースだけでも時間がかかる。
    // 直近に開いた数件をメモリに残して、戻る・タブ切り替えを速くする。
    private val bodyCache = object : LinkedHashMap<String, LawBody>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LawBody>?): Boolean =
            size > 3
    }
    private val bodyCacheLock = Any()

    init {
        scope.launch {
            sessionStore.session.collect { value ->
                cachedSession = value
                _session.value = value
            }
        }
    }

    suspend fun readSession(): Session? = sessionStore.session.first()

    fun adoptSession(session: Session) {
        cachedSession = session
        _session.value = session
    }

    private fun api(session: Session = cachedSession ?: throw UnauthorizedException()): ElawsApi {
        val current = cachedApi
        if (current != null && current.first == session) return current.second
        val created = ApiClient.create(session.serverUrl) { cachedSession?.token }
        cachedApi = session to created
        return created
    }

    suspend fun login(serverUrl: String, username: String, password: String): Session {
        val normalized = ApiClient.normalizeServerUrl(serverUrl)
        val api = ApiClient.create(normalized) { null }
        val response = try {
            api.login(LoginRequest(username.trim(), password))
        } catch (e: UnauthorizedException) {
            throw ElawsException("ユーザー名またはパスワードが違います", 401)
        } catch (e: HttpException) {
            throw ApiClient.parseError(e)
        } catch (e: IOException) {
            throw ElawsException("サーバーに接続できません。URL を確認してください。")
        }
        val session = Session(normalized, response.user.username, response.token)
        sessionStore.save(session)
        cachedSession = session
        _session.value = session
        return session
    }

    /** Returns true when the saved token is still valid. Network errors keep it. */
    suspend fun checkSession(): Boolean {
        val current = cachedSession ?: return false
        return try {
            api(current).me()
            true
        } catch (_: UnauthorizedException) {
            clearSession()
            false
        } catch (_: HttpException) {
            true
        } catch (_: IOException) {
            true
        }
    }

    suspend fun logout() {
        runCatching { api().logout() }
        clearSession()
    }

    private suspend fun clearSession() {
        cachedSession = null
        cachedApi = null
        _session.value = null
        synchronized(bodyCacheLock) { bodyCache.clear() }
        sessionStore.clear()
    }

    private suspend fun <T> call(block: suspend (ElawsApi) -> T): T {
        return try {
            block(api())
        } catch (e: UnauthorizedException) {
            clearSession()
            throw e
        } catch (e: HttpException) {
            throw ApiClient.parseError(e)
        } catch (e: IOException) {
            throw ElawsException(e.message ?: "通信に失敗しました")
        }
    }

    suspend fun laws(): List<DownloadedLaw> = call { it.laws().laws }

    suspend fun lawBody(lawId: String): LawBody {
        synchronized(bodyCacheLock) { bodyCache[lawId] }?.let { return it }
        val body = call { it.lawBody(lawId) }
        synchronized(bodyCacheLock) { bodyCache[lawId] = body }
        return body
    }

    suspend fun deleteLaw(lawId: String) {
        call { it.deleteLaw(lawId) }
        synchronized(bodyCacheLock) { bodyCache.remove(lawId) }
    }

    suspend fun setLawFolder(filename: String, path: String) {
        call { it.setLawFolder(filename, SetLawFolderRequest(path)) }
    }

    suspend fun searchLaws(query: String): List<EgovLawItem> = call {
        it.searchLaws(query, 30).laws
    }

    suspend fun lawRevisions(key: String): List<EgovLawItem> = call {
        it.lawRevisions(key).laws
    }

    suspend fun downloadLaw(
        lawId: String,
        revisionId: String? = null,
        temporary: Boolean = false,
        autoLatest: Boolean? = null,
    ): DownloadResponse = call {
        it.downloadLaw(
            lawId,
            revisionId,
            if (temporary) 1 else null,
            autoLatest?.let { enabled -> if (enabled) 1 else 0 },
        )
    }.also {
        synchronized(bodyCacheLock) { bodyCache.remove(it.lawId) }
    }

    suspend fun selections(lawId: String): List<SelectionObject> = call {
        it.selections(lawId).selections
    }

    suspend fun createSelection(request: SelectionCreateRequest): String = call {
        it.createSelection(request).uuid
    }

    suspend fun patchSelection(uuid: String, request: PatchSelectionRequest) {
        call { it.patchSelection(uuid, request) }
    }

    suspend fun deleteSelection(uuid: String) {
        call { it.deleteSelection(uuid) }
    }

    suspend fun bookmarks(lawNo: String? = null): List<Bookmark> = call {
        it.bookmarks(lawNo).bookmarks
    }

    suspend fun createBookmark(request: BookmarkCreateRequest): String = call {
        it.createBookmark(request).uuid
    }

    suspend fun deleteBookmark(uuid: String) {
        call { it.deleteBookmark(uuid) }
    }

    suspend fun tags(lawNo: String? = null): TagsResponse = call {
        it.tags(lawNo)
    }

    suspend fun updateTagTitle(tagNumber: Int, title: String) {
        call { it.patchTag(tagNumber, TagPatchRequest(title)) }
    }

    suspend fun createTag(lawNo: String, anchor: String, tagNumber: Int): String = call {
        it.createTag(TagCreateRequest(lawNo, anchor, tagNumber)).uuid
    }

    suspend fun deleteTag(uuid: String) {
        call { it.deleteTag(uuid) }
    }

    suspend fun folders(): List<Folder> = call { it.folders().folders }

    suspend fun createFolder(title: String, parentUuid: String?, order: Int? = null): Folder = call {
        it.createFolder(FolderCreateRequest(title, parentUuid, order)).folder
    }

    suspend fun renameFolder(uuid: String, title: String) {
        call { it.renameFolder(uuid, FolderRenameRequest(title)) }
    }

    suspend fun deleteFolder(uuid: String) {
        call { it.deleteFolder(uuid) }
    }

    suspend fun tabs(): List<UserTab> = call { it.tabs().tabs }

    suspend fun putTabs(tabs: List<UserTab>) {
        call { it.putTabs(PutTabsRequest(tabs)) }
    }

    suspend fun roppoSets(): List<RoppoSet> = call { it.roppoSets().sets }

    suspend fun ensureRoppoSets(sets: List<BuiltinRoppoSetInput>): List<RoppoSet> = call {
        it.ensureRoppoSets(EnsureRoppoSetsRequest(sets)).sets
    }

    suspend fun createRoppoSet(name: String): RoppoSet = call {
        it.createRoppoSet(CreateRoppoSetRequest(name)).set
    }

    suspend fun replaceRoppoSet(uuid: String, input: RoppoSetInput): RoppoSet = call {
        it.replaceRoppoSet(uuid, input).set
    }

    suspend fun deleteRoppoSet(uuid: String) {
        call { it.deleteRoppoSet(uuid) }
    }

    suspend fun searchGlobal(query: String): List<SearchHit> = call {
        it.searchGlobal(query, 50).hits
    }

    suspend fun searchInLaw(lawId: String, query: String): List<SearchHit> = call {
        it.searchInLaw(lawId, query, 50).hits
    }

    suspend fun exportBundleJson(): String = call { it.exportBundle().toString() }

    suspend fun importBundleJson(json: String): MergeStats? = call {
        val bundle = ApiClient.json.parseToJsonElement(json).jsonObject
        it.importBundle(bundle).stats
    }

    suspend fun backup(): String = call { it.backup().path }
}
