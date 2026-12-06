package jp.nananek.elaws.data

import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface ElawsApi {
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @GET("auth/me")
    suspend fun me(): MeResponse

    @POST("auth/logout")
    suspend fun logout(): OkResponse

    @GET("laws")
    suspend fun laws(): LawsResponse

    @GET("laws/search")
    suspend fun searchLaws(
        @Query("q") q: String,
        @Query("limit") limit: Int = 30,
    ): EgovLawList

    @GET("law-revisions/{key}")
    suspend fun lawRevisions(@Path("key") key: String): EgovLawList

    @POST("laws/{lawId}/download")
    suspend fun downloadLaw(
        @Path("lawId") lawId: String,
        @Query("revisionId") revisionId: String? = null,
        @Query("temporary") temporary: Int? = null,
        @Query("autoLatest") autoLatest: Int? = null,
    ): DownloadResponse

    @GET("laws/{lawId}/body")
    suspend fun lawBody(@Path("lawId") lawId: String): LawBody

    @DELETE("laws/{lawId}")
    suspend fun deleteLaw(@Path("lawId") lawId: String): OkResponse

    @PATCH("laws/{filename}/parent")
    suspend fun setLawFolder(
        @Path("filename") filename: String,
        @Body body: SetLawFolderRequest,
    ): OkResponse

    @GET("laws/{lawId}/selections")
    suspend fun selections(@Path("lawId") lawId: String): SelectionsResponse

    @POST("selections")
    suspend fun createSelection(@Body body: SelectionCreateRequest): UuidResponse

    @PATCH("selections/{uuid}")
    suspend fun patchSelection(
        @Path("uuid") uuid: String,
        @Body body: PatchSelectionRequest,
    ): OkResponse

    @DELETE("selections/{uuid}")
    suspend fun deleteSelection(@Path("uuid") uuid: String): OkResponse

    @GET("bookmarks")
    suspend fun bookmarks(@Query("lawNo") lawNo: String? = null): BookmarksResponse

    @POST("bookmarks")
    suspend fun createBookmark(@Body body: BookmarkCreateRequest): UuidResponse

    @DELETE("bookmarks/{uuid}")
    suspend fun deleteBookmark(@Path("uuid") uuid: String): OkResponse

    @GET("tags")
    suspend fun tags(@Query("lawNo") lawNo: String? = null): TagsResponse

    @PATCH("tags/{tagNumber}")
    suspend fun patchTag(
        @Path("tagNumber") tagNumber: Int,
        @Body body: TagPatchRequest,
    ): OkResponse

    @POST("tags/applications")
    suspend fun createTag(@Body body: TagCreateRequest): UuidResponse

    @DELETE("tags/applications/{uuid}")
    suspend fun deleteTag(@Path("uuid") uuid: String): OkResponse

    @GET("folders")
    suspend fun folders(): FoldersResponse

    @POST("folders")
    suspend fun createFolder(@Body body: FolderCreateRequest): FolderCreateResponse

    @PATCH("folders/{uuid}")
    suspend fun renameFolder(
        @Path("uuid") uuid: String,
        @Body body: FolderRenameRequest,
    ): OkResponse

    @DELETE("folders/{uuid}")
    suspend fun deleteFolder(@Path("uuid") uuid: String): OkResponse

    @GET("tabs")
    suspend fun tabs(): TabsResponse

    @PUT("tabs")
    suspend fun putTabs(@Body body: PutTabsRequest): OkResponse

    @GET("roppo-sets")
    suspend fun roppoSets(): RoppoSetsResponse

    @POST("roppo-sets/ensure")
    suspend fun ensureRoppoSets(@Body body: EnsureRoppoSetsRequest): RoppoSetsResponse

    @POST("roppo-sets")
    suspend fun createRoppoSet(@Body body: CreateRoppoSetRequest): RoppoSetResponse

    @PUT("roppo-sets/{uuid}")
    suspend fun replaceRoppoSet(
        @Path("uuid") uuid: String,
        @Body body: RoppoSetInput,
    ): RoppoSetResponse

    @DELETE("roppo-sets/{uuid}")
    suspend fun deleteRoppoSet(@Path("uuid") uuid: String): OkResponse

    @GET("search/global")
    suspend fun searchGlobal(
        @Query("q") q: String,
        @Query("limit") limit: Int = 50,
    ): SearchResponse

    @GET("search/in-law/{lawId}")
    suspend fun searchInLaw(
        @Path("lawId") lawId: String,
        @Query("q") q: String,
        @Query("limit") limit: Int = 50,
    ): SearchResponse

    @GET("export")
    suspend fun exportBundle(): JsonObject

    @POST("import")
    suspend fun importBundle(@Body bundle: JsonObject): ImportResponse

    @POST("backup")
    suspend fun backup(): BackupResponse
}
