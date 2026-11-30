package com.example.data.drive

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.DevicePhotoItem
import com.example.data.repository.PhotoRepository
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed class DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome()
    data class NeedsUserConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome()
    data class Error(val message: String) : DriveAuthOutcome()
}

sealed class DriveBackupOutcome {
    data class Success(
        val uploadedCount: Int,
        val skippedCount: Int,
        val totalCount: Int
    ) : DriveBackupOutcome()
    data object AuthRequired : DriveBackupOutcome()
    data class Failed(val message: String) : DriveBackupOutcome()
}

private sealed class DriveCallResult<out T> {
    data class Ok<T>(val value: T) : DriveCallResult<T>()
    data object Unauthorized : DriveCallResult<Nothing>()
    data class HttpError(val code: Int, val detail: String) : DriveCallResult<Nothing>()
}

@JsonClass(generateAdapter = false)
private data class DriveFileDto(
    val id: String,
    val name: String,
    val size: String? = null
)

@JsonClass(generateAdapter = false)
private data class DriveFileListDto(
    val nextPageToken: String? = null,
    val files: List<DriveFileDto> = emptyList()
)

class GoogleDriveBackupManager(
    private val context: Context,
    private val photoRepository: PhotoRepository
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val fileListAdapter = moshi.adapter(DriveFileListDto::class.java)
    private val fileAdapter = moshi.adapter(DriveFileDto::class.java)

    suspend fun authorizeDrive(activity: Activity? = null): DriveAuthOutcome = suspendCancellableCoroutine { cont ->
        val authRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()

        val client = if (activity != null) {
            Identity.getAuthorizationClient(activity)
        } else {
            Identity.getAuthorizationClient(context.applicationContext)
        }

        client.authorize(authRequest)
            .addOnSuccessListener { result ->
                if (!cont.isActive) return@addOnSuccessListener
                val pending = result.pendingIntent
                val token = result.accessToken
                when {
                    result.hasResolution() && pending != null ->
                        cont.resume(DriveAuthOutcome.NeedsUserConsent(pending))
                    !token.isNullOrBlank() ->
                        cont.resume(DriveAuthOutcome.Authorized(token))
                    else ->
                        cont.resume(DriveAuthOutcome.Error("Token Google Drive non disponibile"))
                }
            }
            .addOnFailureListener { err ->
                if (cont.isActive) {
                    cont.resume(DriveAuthOutcome.Error(formatAuthFailure(err)))
                }
            }
    }

    fun extractAuthorizationOutcome(
        data: Intent?,
        resultCode: Int = Activity.RESULT_OK,
        activity: Activity? = null
    ): DriveAuthOutcome {
        if (resultCode != Activity.RESULT_OK && data == null) {
            return DriveAuthOutcome.Error("Autorizzazione Google Drive annullata")
        }
        return runCatching {
            val client = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context.applicationContext)
            }
            val result = client.getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            when {
                !token.isNullOrBlank() -> DriveAuthOutcome.Authorized(token)
                result.hasResolution() && result.pendingIntent != null ->
                    DriveAuthOutcome.NeedsUserConsent(result.pendingIntent!!)
                else -> DriveAuthOutcome.Error("Autorizzazione Google Drive annullata")
            }
        }.getOrElse { err ->
            DriveAuthOutcome.Error(formatAuthFailure(err))
        }
    }

    suspend fun backupDevicePhotos(
        saveFolderName: String,
        customTreeUri: String?,
        activity: Activity? = null,
        preauthorizedAccessToken: String? = null
    ): DriveBackupOutcome = withContext(Dispatchers.IO) {
        var accessToken = preauthorizedAccessToken?.takeIf { it.isNotBlank() }
            ?: when (val auth = authorizeDrive(activity)) {
                is DriveAuthOutcome.Authorized -> auth.accessToken
                is DriveAuthOutcome.NeedsUserConsent -> return@withContext DriveBackupOutcome.AuthRequired
                is DriveAuthOutcome.Error -> return@withContext DriveBackupOutcome.Failed(auth.message)
            }

        val photos = photoRepository.loadPhotosFromDevice(saveFolderName, customTreeUri)
        if (photos.isEmpty()) {
            return@withContext DriveBackupOutcome.Success(uploadedCount = 0, skippedCount = 0, totalCount = 0)
        }

        val folderResult = findOrCreateBackupFolder(accessToken).let { firstAttempt ->
            if (firstAttempt is DriveCallResult.Unauthorized && !preauthorizedAccessToken.isNullOrBlank()) {
                when (val refreshed = authorizeDrive(activity)) {
                    is DriveAuthOutcome.Authorized -> {
                        accessToken = refreshed.accessToken
                        findOrCreateBackupFolder(accessToken)
                    }
                    is DriveAuthOutcome.NeedsUserConsent -> return@withContext DriveBackupOutcome.AuthRequired
                    is DriveAuthOutcome.Error -> return@withContext DriveBackupOutcome.Failed(refreshed.message)
                }
            } else {
                firstAttempt
            }
        }

        val folderId = when (folderResult) {
            is DriveCallResult.Ok -> folderResult.value
            is DriveCallResult.Unauthorized -> return@withContext DriveBackupOutcome.AuthRequired
            is DriveCallResult.HttpError -> {
                return@withContext DriveBackupOutcome.Failed(
                    formatDriveHttpError("Impossibile accedere a Google Drive", folderResult.code, folderResult.detail)
                )
            }
        }

        val existingFiles = when (val listResult = listExistingFilesInFolder(accessToken, folderId)) {
            is DriveCallResult.Ok -> listResult.value
            is DriveCallResult.Unauthorized -> return@withContext DriveBackupOutcome.AuthRequired
            is DriveCallResult.HttpError -> {
                return@withContext DriveBackupOutcome.Failed(
                    formatDriveHttpError("Impossibile leggere la cartella Drive", listResult.code, listResult.detail)
                )
            }
        }

        var uploaded = 0
        var skipped = 0
        var unreadable = 0

        for (photo in photos) {
            val existing = existingFiles[photo.fileName]
            val existingSize = existing?.size?.toLongOrNull() ?: -1L
            if (existing != null && photo.fileSizeBytes > 0L && existingSize == photo.fileSizeBytes) {
                skipped++
                continue
            }

            val bytes = readPhotoBytes(photo)
            if (bytes == null || bytes.isEmpty()) {
                unreadable++
                continue
            }

            if (existing != null && existingSize == bytes.size.toLong()) {
                skipped++
                continue
            }

            val uploadResult = if (existing != null && DRIVE_ID_REGEX.matches(existing.id)) {
                updateDriveFile(accessToken, existing.id, photo.fileName, bytes)
            } else {
                createDriveFile(accessToken, folderId, photo.fileName, bytes)
            }

            when (uploadResult) {
                is DriveCallResult.Ok -> uploaded++
                is DriveCallResult.Unauthorized -> return@withContext DriveBackupOutcome.AuthRequired
                is DriveCallResult.HttpError -> {
                    return@withContext DriveBackupOutcome.Failed(
                        formatDriveHttpError("Errore caricamento ${photo.fileName}", uploadResult.code, uploadResult.detail)
                    )
                }
            }
        }

        if (uploaded == 0 && skipped == 0 && unreadable > 0) {
            return@withContext DriveBackupOutcome.Failed("Impossibile leggere i file delle foto sul dispositivo")
        }

        DriveBackupOutcome.Success(
            uploadedCount = uploaded,
            skippedCount = skipped,
            totalCount = photos.size - unreadable
        )
    }

    private fun readPhotoBytes(photo: DevicePhotoItem): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(photo.uri)?.use { it.readBytes() }
        }.getOrNull()
    }

    private fun findOrCreateBackupFolder(accessToken: String): DriveCallResult<String> {
        val query = "name = '$BACKUP_FOLDER_NAME' and mimeType = '$FOLDER_MIME' and trashed = false"
        val listUri = Uri.Builder()
            .scheme("https")
            .authority("www.googleapis.com")
            .path("drive/v3/files")
            .appendQueryParameter("q", query)
            .appendQueryParameter("fields", "files(id,name)")
            .appendQueryParameter("spaces", "drive")
            .build()
            .toString()

        val findReq = Request.Builder()
            .url(listUri)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val findOutcome = runCatching {
            httpClient.newCall(findReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) return@use DriveCallResult.Unauthorized
                if (!resp.isSuccessful) return@use DriveCallResult.HttpError(resp.code, extractDriveErrorMessage(body))
                val parsed = fileListAdapter.fromJson(body)
                val existingId = parsed?.files?.firstOrNull()?.id
                if (!existingId.isNullOrBlank() && DRIVE_ID_REGEX.matches(existingId)) {
                    DriveCallResult.Ok(existingId)
                } else {
                    DriveCallResult.Ok("")
                }
            }
        }.getOrElse { err ->
            return DriveCallResult.HttpError(0, err.localizedMessage ?: "Errore di rete")
        }

        when (findOutcome) {
            is DriveCallResult.Ok -> if (findOutcome.value.isNotEmpty()) return findOutcome
            is DriveCallResult.Unauthorized -> return DriveCallResult.Unauthorized
            is DriveCallResult.HttpError -> return findOutcome
        }

        val folderPayload = JSONObject().apply {
            put("name", BACKUP_FOLDER_NAME)
            put("mimeType", FOLDER_MIME)
        }.toString()

        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id,name")
            .header("Authorization", "Bearer $accessToken")
            .post(folderPayload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return runCatching {
            httpClient.newCall(createReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) return@use DriveCallResult.Unauthorized
                if (!resp.isSuccessful) return@use DriveCallResult.HttpError(resp.code, extractDriveErrorMessage(body))
                val created = fileAdapter.fromJson(body)
                val id = created?.id?.takeIf { DRIVE_ID_REGEX.matches(it) }
                if (id != null) {
                    DriveCallResult.Ok(id)
                } else {
                    DriveCallResult.HttpError(resp.code, "ID cartella Drive non valido")
                }
            }
        }.getOrElse { err ->
            DriveCallResult.HttpError(0, err.localizedMessage ?: "Errore di rete")
        }
    }

    private fun listExistingFilesInFolder(
        accessToken: String,
        folderId: String
    ): DriveCallResult<Map<String, DriveFileDto>> {
        if (!DRIVE_ID_REGEX.matches(folderId)) {
            return DriveCallResult.HttpError(400, "ID cartella Drive non valido")
        }
        val result = mutableMapOf<String, DriveFileDto>()
        var pageToken: String? = null

        do {
            val builder = Uri.Builder()
                .scheme("https")
                .authority("www.googleapis.com")
                .path("drive/v3/files")
                .appendQueryParameter("q", "'$folderId' in parents and trashed = false")
                .appendQueryParameter("fields", "nextPageToken,files(id,name,size)")
                .appendQueryParameter("pageSize", "500")
            if (!pageToken.isNullOrBlank()) {
                builder.appendQueryParameter("pageToken", pageToken)
            }

            val req = Request.Builder()
                .url(builder.build().toString())
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            val pageResult = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401) return@use DriveCallResult.Unauthorized
                    if (!resp.isSuccessful) return@use DriveCallResult.HttpError(resp.code, extractDriveErrorMessage(body))
                    val parsed = fileListAdapter.fromJson(body)
                        ?: return@use DriveCallResult.HttpError(resp.code, "Risposta Drive non valida")
                    DriveCallResult.Ok(parsed)
                }
            }.getOrElse { err ->
                return DriveCallResult.HttpError(0, err.localizedMessage ?: "Errore di rete")
            }

            when (pageResult) {
                is DriveCallResult.Ok -> {
                    pageResult.value.files.forEach { file ->
                        result[file.name] = file
                    }
                    pageToken = pageResult.value.nextPageToken
                }
                is DriveCallResult.Unauthorized -> return DriveCallResult.Unauthorized
                is DriveCallResult.HttpError -> return pageResult
            }
        } while (!pageToken.isNullOrBlank())

        return DriveCallResult.Ok(result)
    }

    private fun createDriveFile(
        accessToken: String,
        folderId: String,
        fileName: String,
        bytes: ByteArray
    ): DriveCallResult<Unit> {
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("parents", JSONArray().put(folderId))
        }.toString()

        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataJson.toRequestBody(JSON_MEDIA_TYPE))
            .addPart(bytes.toRequestBody(JPEG_MEDIA_TYPE))
            .build()

        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(body)
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401) return@use DriveCallResult.Unauthorized
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    return@use DriveCallResult.HttpError(resp.code, extractDriveErrorMessage(errBody))
                }
                DriveCallResult.Ok(Unit)
            }
        }.getOrElse { err ->
            DriveCallResult.HttpError(0, err.localizedMessage ?: "Errore di rete")
        }
    }

    private fun updateDriveFile(
        accessToken: String,
        fileId: String,
        fileName: String,
        bytes: ByteArray
    ): DriveCallResult<Unit> {
        if (!DRIVE_ID_REGEX.matches(fileId)) {
            return DriveCallResult.HttpError(400, "ID file Drive non valido")
        }
        val metadataJson = JSONObject().apply {
            put("name", fileName)
        }.toString()

        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataJson.toRequestBody(JSON_MEDIA_TYPE))
            .addPart(bytes.toRequestBody(JPEG_MEDIA_TYPE))
            .build()

        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .patch(body)
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401) return@use DriveCallResult.Unauthorized
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    return@use DriveCallResult.HttpError(resp.code, extractDriveErrorMessage(errBody))
                }
                DriveCallResult.Ok(Unit)
            }
        }.getOrElse { err ->
            DriveCallResult.HttpError(0, err.localizedMessage ?: "Errore di rete")
        }
    }

    private fun formatAuthFailure(err: Throwable): String {
        val apiException = err as? ApiException
        return when (apiException?.statusCode) {
            CommonStatusCodes.CANCELED -> "Autorizzazione Google Drive annullata"
            CommonStatusCodes.NETWORK_ERROR -> "Errore di rete durante il collegamento a Google Drive"
            CommonStatusCodes.SIGN_IN_REQUIRED -> "Seleziona un account Google sul dispositivo"
            CommonStatusCodes.DEVELOPER_ERROR ->
                "Client OAuth Android non configurato per questa firma (codice 10)"
            null -> err.localizedMessage ?: "Autorizzazione Google Drive non riuscita"
            else -> "Autorizzazione Google Drive non riuscita (codice ${apiException.statusCode})"
        }
    }

    private fun extractDriveErrorMessage(body: String): String {
        return runCatching {
            val root = JSONObject(body)
            root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: ""
        }.getOrDefault("")
    }

    private fun formatDriveHttpError(prefix: String, code: Int, detail: String): String {
        return when {
            code == 403 && detail.contains("has not been used", ignoreCase = true) ->
                "$prefix: Google Drive API non abilitata sul progetto Cloud"
            code == 403 -> "$prefix: accesso Drive negato (403)"
            code > 0 && detail.isNotBlank() -> "$prefix ($code): $detail"
            code > 0 -> "$prefix (HTTP $code)"
            detail.isNotBlank() -> "$prefix: $detail"
            else -> prefix
        }
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val BACKUP_FOLDER_NAME = "GeoScatto Backup"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
        private val DRIVE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{4,128}$")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()
    }
}
