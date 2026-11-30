package com.example.data.repository

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.data.banner.PhotoBannerRenderer
import com.example.data.exif.ExifMetadataHelper
import com.example.data.model.BannerStyle
import com.example.data.model.DevicePhotoItem
import com.example.data.model.PhotoExifMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhotoRepository(private val context: Context) {

    fun createTempCacheFile(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return File(context.cacheDir, "GeoScatto_${stamp}_GS_.jpg")
    }

    suspend fun saveCapturedPhotoToDevice(
        tempFile: File,
        latitude: Double,
        longitude: Double,
        locationLabel: String?,
        capturedAtMillis: Long,
        applyBanner: Boolean,
        bannerStyle: BannerStyle = BannerStyle.COMPLETE,
        saveFolderName: String,
        customTreeUri: String?
    ): DevicePhotoItem = withContext(Dispatchers.IO) {
        try {
            if (applyBanner) {
                PhotoBannerRenderer.applyLocationBanner(
                    file = tempFile,
                    latitude = latitude,
                    longitude = longitude,
                    locationLabel = locationLabel,
                    capturedAtMillis = capturedAtMillis,
                    bannerStyle = bannerStyle
                )
            }

            ExifMetadataHelper.writePhotoMetadata(
                file = tempFile,
                latitude = latitude,
                longitude = longitude,
                capturedAtMillis = capturedAtMillis,
                notes = locationLabel,
                preserveExistingMakeModel = applyBanner
            )

            val displayName = ensureGsSuffixFileName(tempFile.name)
            val savedUri = writeFileToSelectedFolder(
                source = tempFile,
                displayName = displayName,
                saveFolderName = saveFolderName,
                customTreeUri = customTreeUri
            ) ?: error("Impossibile salvare la foto nella cartella selezionata")

            val metadata = ExifMetadataHelper.readPhotoMetadata(tempFile)
            DevicePhotoItem(
                uriString = savedUri.toString(),
                fileName = displayName,
                latitude = latitude,
                longitude = longitude,
                locationLabel = locationLabel,
                capturedAtMillis = capturedAtMillis,
                notes = metadata.userComment.orEmpty(),
                cameraMakeModel = metadata.makeModel.orEmpty(),
                widthPx = metadata.widthPx,
                heightPx = metadata.heightPx,
                fileSizeBytes = metadata.fileSizeBytes
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun importPhotoToDeviceFolder(
        sourceUri: Uri,
        activeLatitude: Double?,
        activeLongitude: Double?,
        locationLabel: String?,
        applyBanner: Boolean,
        bannerStyle: BannerStyle = BannerStyle.COMPLETE,
        saveFolderName: String,
        customTreeUri: String?,
        resolveAddress: suspend (Double, Double) -> String?
    ): DevicePhotoItem = withContext(Dispatchers.IO) {
        val tempFile = createTempCacheFile()
        try {
            val mimeType = context.contentResolver.getType(sourceUri).orEmpty()
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                if (mimeType == "image/jpeg" || mimeType == "image/jpg") {
                    FileOutputStream(tempFile).use { output -> input.copyTo(output) }
                } else {
                    val bitmap = BitmapFactory.decodeStream(input)
                        ?: error("Impossibile decodificare l'immagine")
                    FileOutputStream(tempFile).use { output ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output)
                    }
                    bitmap.recycle()
                }
            } ?: error("Impossibile leggere il file selezionato")

            val existingExif = ExifInterface(tempFile.absolutePath)
            val existingLatLong = existingExif.latLong
            val existingDateMillis = ExifMetadataHelper.parseExifDateTimeMillis(existingExif)

            val finalLat = activeLatitude ?: existingLatLong?.getOrNull(0)
            val finalLon = activeLongitude ?: existingLatLong?.getOrNull(1)
            val finalTimestamp = existingDateMillis ?: System.currentTimeMillis()
            val finalLabel = locationLabel?.takeIf { it.isNotBlank() }
                ?: if (finalLat != null && finalLon != null) resolveAddress(finalLat, finalLon) else null

            if (applyBanner && finalLat != null && finalLon != null) {
                PhotoBannerRenderer.applyLocationBanner(
                    file = tempFile,
                    latitude = finalLat,
                    longitude = finalLon,
                    locationLabel = finalLabel,
                    capturedAtMillis = finalTimestamp,
                    bannerStyle = bannerStyle
                )
            }

            ExifMetadataHelper.writePhotoMetadata(
                file = tempFile,
                latitude = finalLat,
                longitude = finalLon,
                capturedAtMillis = finalTimestamp,
                notes = finalLabel,
                preserveExistingMakeModel = true
            )

            val displayName = ensureGsSuffixFileName(tempFile.name)
            val savedUri = writeFileToSelectedFolder(
                source = tempFile,
                displayName = displayName,
                saveFolderName = saveFolderName,
                customTreeUri = customTreeUri
            ) ?: error("Impossibile copiare la foto nella cartella selezionata")

            val metadata = ExifMetadataHelper.readPhotoMetadata(tempFile)
            DevicePhotoItem(
                uriString = savedUri.toString(),
                fileName = displayName,
                latitude = finalLat,
                longitude = finalLon,
                locationLabel = finalLabel,
                capturedAtMillis = finalTimestamp,
                notes = metadata.userComment.orEmpty(),
                cameraMakeModel = metadata.makeModel.orEmpty(),
                widthPx = metadata.widthPx,
                heightPx = metadata.heightPx,
                fileSizeBytes = metadata.fileSizeBytes
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun loadPhotosFromDevice(
        saveFolderName: String,
        customTreeUri: String?
    ): List<DevicePhotoItem> = withContext(Dispatchers.IO) {
        if (!customTreeUri.isNullOrBlank()) {
            loadPhotosFromTreeUri(Uri.parse(customTreeUri))
        } else {
            loadPhotosFromMediaStore(saveFolderName)
        }
    }

    private fun loadPhotosFromMediaStore(folderName: String): List<DevicePhotoItem> {
        val result = mutableListOf<DevicePhotoItem>()
        val resolver = context.contentResolver
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.SIZE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ? AND ${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?"
        }
        val selectionArgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf("%_GS_%", "%$folderName%")
        } else {
            arrayOf("%_GS_%")
        }

        runCatching {
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val addedSec = cursor.getLong(dateCol)
                    val size = cursor.getLong(sizeCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                    val exif = ExifMetadataHelper.readPhotoMetadata(context, uri, size)
                    val capturedMillis = ExifMetadataHelper.parseExifDateStringMillis(exif?.dateTimeOriginal)
                        ?: (addedSec * 1000L)

                    result.add(
                        DevicePhotoItem(
                            uriString = uri.toString(),
                            fileName = name,
                            latitude = exif?.latitude,
                            longitude = exif?.longitude,
                            locationLabel = exif?.userComment?.takeIf { it.isNotBlank() },
                            capturedAtMillis = capturedMillis,
                            notes = exif?.userComment.orEmpty(),
                            cameraMakeModel = exif?.makeModel.orEmpty(),
                            widthPx = exif?.widthPx ?: 0,
                            heightPx = exif?.heightPx ?: 0,
                            fileSizeBytes = size
                        )
                    )
                }
            }
        }
        return result.sortedByDescending { it.capturedAtMillis }
    }

    private fun loadPhotosFromTreeUri(treeUri: Uri): List<DevicePhotoItem> {
        val result = mutableListOf<DevicePhotoItem>()
        val resolver = context.contentResolver
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )

        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: continue
                    val mime = cursor.getString(mimeCol).orEmpty()
                    if (!mime.startsWith("image/") && !name.endsWith(".jpg", ignoreCase = true)) continue
                    if (!name.contains("_GS_")) continue

                    val modified = cursor.getLong(modCol)
                    val size = cursor.getLong(sizeCol)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val exif = ExifMetadataHelper.readPhotoMetadata(context, docUri, size)
                    val capturedMillis = ExifMetadataHelper.parseExifDateStringMillis(exif?.dateTimeOriginal)
                        ?: modified

                    result.add(
                        DevicePhotoItem(
                            uriString = docUri.toString(),
                            fileName = name,
                            latitude = exif?.latitude,
                            longitude = exif?.longitude,
                            locationLabel = exif?.userComment?.takeIf { it.isNotBlank() },
                            capturedAtMillis = capturedMillis,
                            notes = exif?.userComment.orEmpty(),
                            cameraMakeModel = exif?.makeModel.orEmpty(),
                            widthPx = exif?.widthPx ?: 0,
                            heightPx = exif?.heightPx ?: 0,
                            fileSizeBytes = size
                        )
                    )
                }
            }
        }
        return result.sortedByDescending { it.capturedAtMillis }
    }

    suspend fun readLiveExif(uri: Uri, fileSizeBytes: Long = 0L): PhotoExifMetadata? = withContext(Dispatchers.IO) {
        ExifMetadataHelper.readPhotoMetadata(context, uri, fileSizeBytes)
    }

    suspend fun updatePhotoMetadata(
        photoUri: Uri,
        newLatitude: Double,
        newLongitude: Double,
        newCapturedAtMillis: Long,
        newNotes: String
    ): PhotoExifMetadata? = withContext(Dispatchers.IO) {
        ExifMetadataHelper.writePhotoMetadata(
            context = context,
            uri = photoUri,
            latitude = newLatitude,
            longitude = newLongitude,
            capturedAtMillis = newCapturedAtMillis,
            notes = newNotes
        )
        ExifMetadataHelper.readPhotoMetadata(context, photoUri)
    }

    suspend fun deletePhoto(photoUri: Uri, isCustomTree: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (isCustomTree) {
                DocumentsContract.deleteDocument(context.contentResolver, photoUri)
            } else {
                context.contentResolver.delete(photoUri, null, null) > 0
            }
        }.getOrDefault(false)
    }

    fun ensureGsSuffixFileName(fileName: String): String {
        val base = fileName.substringBeforeLast('.')
        return if (base.endsWith("GS_")) "$base.jpg" else "${base}_GS_.jpg"
    }

    private fun writeFileToSelectedFolder(
        source: File,
        displayName: String,
        saveFolderName: String,
        customTreeUri: String?
    ): Uri? {
        if (!customTreeUri.isNullOrBlank()) {
            val treeUri = Uri.parse(customTreeUri)
            val created = runCatching {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                DocumentsContract.createDocument(context.contentResolver, parentUri, "image/jpeg", displayName)
            }.getOrNull()
            if (created != null) {
                val ok = runCatching {
                    context.contentResolver.openOutputStream(created)?.use { out ->
                        source.inputStream().use { it.copyTo(out) }
                    } != null
                }.getOrDefault(false)
                if (ok) return created
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, created) }
            }
        }

        val folder = saveFolderName.trim().ifBlank { "GeoScatto" }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$folder")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null

        val copied = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } != null
        }.getOrDefault(false)

        if (!copied) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            runCatching { resolver.update(uri, values, null, null) }
        }
        return uri
    }
}
