package jp.nananek.elaws.data

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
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
    ): DownloadResponse

    @GET("laws/{lawId}/body")
    suspend fun lawBody(@Path("lawId") lawId: String): LawBody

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

    @GET("folders")
    suspend fun folders(): FoldersResponse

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
}
