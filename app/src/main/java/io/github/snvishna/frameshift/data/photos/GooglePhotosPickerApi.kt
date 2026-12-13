package io.github.snvishna.frameshift.data.photos

import android.net.Uri
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class CreateSessionRequest(
    val pickingConfig: PickingConfig? = null
)

@JsonClass(generateAdapter = true)
data class PickingConfig(
    val maxItemCount: Long = 200L
)

@JsonClass(generateAdapter = true)
data class PollingConfig(
    val pollInterval: String? = null,
    val timeoutIn: String? = null
)

@JsonClass(generateAdapter = true)
data class PickerSessionResponse(
    val id: String,
    val pickerUri: String? = null,
    val pollingConfig: PollingConfig? = null,
    val expireTime: String? = null,
    val mediaItemsSet: Boolean = false
)

@JsonClass(generateAdapter = true)
data class PickedMediaItemsResponse(
    val mediaItems: List<PickedMediaItem>? = null,
    val nextPageToken: String? = null
)

@JsonClass(generateAdapter = true)
data class PickedMediaItem(
    val id: String,
    val type: String? = null,
    val mediaFile: PickedMediaFile? = null
)

@JsonClass(generateAdapter = true)
data class PickedMediaFile(
    val baseUrl: String? = null,
    val mimeType: String? = null,
    val filename: String? = null
)

interface GooglePhotosPickerApi {

    @POST("v1/sessions")
    suspend fun createSession(
        @Header("Authorization") bearerToken: String,
        @Body body: CreateSessionRequest = CreateSessionRequest(PickingConfig(maxItemCount = 200L))
    ): Response<PickerSessionResponse>

    @GET("v1/sessions/{sessionId}")
    suspend fun getSession(
        @Header("Authorization") bearerToken: String,
        @Path("sessionId") sessionId: String
    ): Response<PickerSessionResponse>

    @GET("v1/mediaItems")
    suspend fun listMediaItems(
        @Header("Authorization") bearerToken: String,
        @Query("sessionId") sessionId: String,
        @Query("pageSize") pageSize: Int = 100,
        @Query("pageToken") pageToken: String? = null
    ): Response<PickedMediaItemsResponse>

    @DELETE("v1/sessions/{sessionId}")
    suspend fun deleteSession(
        @Header("Authorization") bearerToken: String,
        @Path("sessionId") sessionId: String
    ): Response<Unit>
}

object GooglePhotosApiFactory {
    const val PICKER_BASE_URL = "https://photospicker.googleapis.com/"
    const val PICKER_SCOPE = "https://www.googleapis.com/auth/photospicker.mediaitems.readonly"

    fun createOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }

    fun createPickerApi(okHttpClient: OkHttpClient): GooglePhotosPickerApi {
        // Adapters are generated at compile time by moshi-kotlin-codegen (@JsonClass), so no
        // reflection (and no kotlin-reflect, ~3 MB) is needed at runtime.
        val moshi = Moshi.Builder().build()

        return Retrofit.Builder()
            .baseUrl(PICKER_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GooglePhotosPickerApi::class.java)
    }

    /**
     * Validates that a picker URI returned by Google Photos Picker API belongs strictly
     * to trusted HTTPS Google Photos hosts before opening it in Custom Tabs.
     */
    fun isTrustedPickerUri(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        if (uri.scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "photos.google.com" || host == "photospicker.googleapis.com"
    }

    /**
     * Validates that a media download baseUrl belongs strictly to trusted HTTPS Google
     * media hosts before attaching an OAuth Bearer token.
     */
    fun isTrustedMediaDownloadUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        if (uri.scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "photospicker.googleapis.com" ||
            host == "lh3.googleusercontent.com" ||
            host.endsWith(".googleusercontent.com")
    }

    fun parseDurationSeconds(duration: String?, defaultSeconds: Long): Long {
        if (duration.isNullOrBlank()) return defaultSeconds
        val trimmed = duration.trim().removeSuffix("s")
        return trimmed.toDoubleOrNull()?.toLong()?.coerceIn(2L, 30L) ?: defaultSeconds
    }
}
