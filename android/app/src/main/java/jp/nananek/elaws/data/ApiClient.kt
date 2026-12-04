package jp.nananek.elaws.data

import jp.nananek.elaws.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

class UnauthorizedException : IOException("authentication required")

class ElawsException(
    message: String,
    val status: Int? = null,
) : IOException(message)

object ApiClient {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = true
        coerceInputValues = true
    }

    fun normalizeServerUrl(input: String): String {
        var value = input.trim()
        if (value.isEmpty()) throw ElawsException("サーバー URL を入力してください")
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://$value"
        }
        value = value.trimEnd('/')
        if (!BuildConfig.DEBUG && value.startsWith("http://")) {
            throw ElawsException("リリース版では https:// の URL を入力してください")
        }
        return when {
            value.endsWith("/api/v1") -> "$value/"
            value.endsWith("/api") -> "$value/v1/"
            else -> "$value/api/v1/"
        }
    }

    fun create(baseUrl: String, tokenProvider: () -> String?): ElawsApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val builder = chain.request().newBuilder()
                tokenProvider()?.takeIf { it.isNotBlank() }?.let {
                    builder.header("Authorization", "Bearer $it")
                }
                val response = chain.proceed(builder.build())
                if (response.code == 401) {
                    response.close()
                    throw UnauthorizedException()
                }
                response
            }
            .apply {
                if (BuildConfig.DEBUG) {
                    addInterceptor(
                        HttpLoggingInterceptor().apply {
                            level = HttpLoggingInterceptor.Level.BASIC
                        },
                    )
                }
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ElawsApi::class.java)
    }

    fun parseError(error: HttpException): ElawsException {
        val raw = runCatching { error.response()?.errorBody()?.string() }.getOrNull()
        val parsed = raw?.let {
            runCatching { json.decodeFromString<ErrorResponse>(it) }.getOrNull()
        }
        val message = parsed?.error?.takeIf { it.isNotBlank() }
            ?: "通信に失敗しました (HTTP ${error.code()})"
        return ElawsException(message, error.code())
    }
}
