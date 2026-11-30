package com.example.data.drive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.DevicePhotoItem
import com.example.data.repository.PhotoRepository
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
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

    suspend fun authorizeDrive(): DriveAuthOutcome = suspendCancellableCoroutine { cont ->
        val authRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()

        Identity.getAuthorizationClient(context)
            .authorize(authRequest)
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
                    cont.resume(
                        DriveAuthOutcome.Error(
                            err.localizedMessage ?: "Autorizzazione Google Drive non riuscita"
                        )
                    )
                }
            }
    }

    fun extractAuthorizationOutcome(data: Intent?): DriveAuthOutcome {
        return runCatching {
            val result = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                DriveAuthOutcome.Authorized(token)
            } else {
                DriveAuthOutcome.Error("Autorizzazione Google Drive annullata")
            }
        }.getOrElse { err ->
            DriveAuthOutcome.Error(err.localizedMessage ?: "Errore autorizzazione Google Drive")
        }
    }

    suspend fun backupDevicePhotos(
        saveFolderName: String,
        customTreeUri: String?
    ): DriveBackupOutcome = withContext(Dispatchers.IO) {
        val auth = authorizeDrive()
        val accessToken = when (auth) {
            is DriveAuthOutcome.Authorized -> auth.accessToken
            is DriveAuthOutcome.NeedsUserConsent -> return@withContext DriveBackupOutcome.AuthRequired
            is DriveAuthOutcome.Error -> return@withContext DriveBackupOutcome.Failed(auth.message)
        }

        val photos = photoRepository.loadPhotosFromDevice(saveFolderName, customTreeUri)
        if (photos.isEmpty()) {
            return@withContext DriveBackupOutcome.Success(uploadedCount = 0, skippedCount = 0, totalCount = 0)
        }

        val folderId = findOrCreateBackupFolder(accessToken)
            ?: return@withContext DriveBackupOutcome.Failed("Impossibile creare la cartella GeoScatto Backup su Drive")

        val existingFiles = listExistingFilesInFolder(accessToken, folderId)
        var uploaded = 0
        var skipped = 0

        for (photo in photos) {
            val existing = existingFiles[photo.fileName]
            val existingSize = existing?.size?.toLongOrNull() ?: -1L
            if (existing != null && photo.fileSizeBytes > 0L && existingSize == photo.fileSizeBytes) {
                skipped++
                continue
            }

            val bytes = readPhotoBytes(photo) ?: continue
            val ok = if (existing != null && DRIVE_ID_REGEX.matches(existing.id)) {
                updateDriveFile(accessToken, existing.id, photo.fileName, bytes)
            } else {
                createDriveFile(accessToken, folderId, photo.fileName, bytes)
            }
            if (ok) {
                uploaded++
            } else {
                return@withContext DriveBackupOutcome.Failed("Errore durante il caricamento di ${photo.fileName}")
            }
        }

        DriveBackupOutcome.Success(
            uploadedCount = uploaded,
            skippedCount = skipped,
            totalCount = photos.size
        )
    }

    private fun readPhotoBytes(photo: DevicePhotoItem): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(photo.uri)?.use { it.readBytes() }
        }.getOrNull()
    }

    private fun findOrCreateBackupFolder(accessToken: String): String? {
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

        runCatching {
            httpClient.newCall(findReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string()
                    val parsed = body?.let { fileListAdapter.fromJson(it) }
                    val existingId = parsed?.files?.firstOrNull()?.id
                    if (!existingId.isNullOrBlank() && DRIVE_ID_REGEX.matches(existingId)) {
                        return existingId
                    }
                }
            }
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
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val created = fileAdapter.fromJson(body)
                created?.id?.takeIf { DRIVE_ID_REGEX.matches(it) }
            }
        }.getOrNull()
    }

    private fun listExistingFilesInFolder(
        accessToken: String,
        folderId: String
    ): Map<String, DriveFileDto> {
        if (!DRIVE_ID_REGEX.matches(folderId)) return emptyMap()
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

            val page = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string() ?: return@use null
                    fileListAdapter.fromJson(body)
                }
            }.getOrNull() ?: break

            page.files.forEach { file ->
                result[file.name] = file
            }
            pageToken = page.nextPageToken
        } while (!pageToken.isNullOrBlank())

        return result
    }

    private fun createDriveFile(
        accessToken: String,
        folderId: String,
        fileName: String,
        bytes: ByteArray
    ): Boolean {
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
            httpClient.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private fun updateDriveFile(
        accessToken: String,
        fileId: String,
        fileName: String,
        bytes: ByteArray
    ): Boolean {
        if (!DRIVE_ID_REGEX.matches(fileId)) return false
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
            httpClient.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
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
