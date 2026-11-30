package com.example.data.exif

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.PhotoExifMetadata
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ExifMetadataHelper {

    private val exifLocalDateFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)

    private val gpsDateFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy:MM:dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    private val gpsTimeFormat: SimpleDateFormat
        get() = SimpleDateFormat("HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    fun writePhotoMetadata(
        file: File,
        latitude: Double?,
        longitude: Double?,
        capturedAtMillis: Long,
        notes: String? = null,
        preserveExistingMakeModel: Boolean = true
    ) {
        applyAttributes(
            exif = ExifInterface(file.absolutePath),
            latitude = latitude,
            longitude = longitude,
            capturedAtMillis = capturedAtMillis,
            notes = notes,
            preserveExistingMakeModel = preserveExistingMakeModel
        )
    }

    fun writePhotoMetadata(
        context: Context,
        uri: Uri,
        latitude: Double?,
        longitude: Double?,
        capturedAtMillis: Long,
        notes: String? = null
    ): Boolean {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                applyAttributes(
                    exif = exif,
                    latitude = latitude,
                    longitude = longitude,
                    capturedAtMillis = capturedAtMillis,
                    notes = notes,
                    preserveExistingMakeModel = true
                )
            } ?: return false
            true
        }.getOrDefault(false)
    }

    private fun applyAttributes(
        exif: ExifInterface,
        latitude: Double?,
        longitude: Double?,
        capturedAtMillis: Long,
        notes: String?,
        preserveExistingMakeModel: Boolean
    ) {
        if (latitude != null && longitude != null) {
            exif.setLatLong(latitude, longitude)
        }

        val captureDate = Date(capturedAtMillis)
        val formattedLocal = exifLocalDateFormat.format(captureDate)
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, formattedLocal)
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, formattedLocal)
        exif.setAttribute(ExifInterface.TAG_DATETIME, formattedLocal)

        exif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, gpsDateFormat.format(captureDate))
        exif.setAttribute(ExifInterface.TAG_GPS_TIMESTAMP, gpsTimeFormat.format(captureDate))

        if (!notes.isNullOrBlank()) {
            exif.setAttribute(ExifInterface.TAG_USER_COMMENT, notes)
        } else {
            exif.setAttribute(ExifInterface.TAG_USER_COMMENT, null)
        }

        if (!preserveExistingMakeModel || exif.getAttribute(ExifInterface.TAG_MAKE).isNullOrBlank()) {
            exif.setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER.orEmpty())
            exif.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL.orEmpty())
        }

        exif.saveAttributes()
    }

    fun readPhotoMetadata(file: File): PhotoExifMetadata {
        val exif = ExifInterface(file.absolutePath)
        return extractMetadata(
            exif = exif,
            fallbackBounds = {
                BitmapFactory.Options().apply { inJustDecodeBounds = true }.also {
                    BitmapFactory.decodeFile(file.absolutePath, it)
                }
            },
            fileSizeBytes = file.length()
        )
    }

    fun readPhotoMetadata(context: Context, uri: Uri, fileSizeBytes: Long = 0L): PhotoExifMetadata? {
        return runCatching {
            val exif = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream)
            } ?: return null
            extractMetadata(
                exif = exif,
                fallbackBounds = {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                    opts
                },
                fileSizeBytes = fileSizeBytes
            )
        }.getOrNull()
    }

    private fun extractMetadata(
        exif: ExifInterface,
        fallbackBounds: () -> BitmapFactory.Options,
        fileSizeBytes: Long
    ): PhotoExifMetadata {
        val latLong = exif.latLong
        var width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
        var height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
        if (width == 0 || height == 0) {
            val bounds = fallbackBounds()
            width = bounds.outWidth.coerceAtLeast(0)
            height = bounds.outHeight.coerceAtLeast(0)
        }

        val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
        val makeModel = listOf(make, model)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
            .ifBlank { "${Build.MANUFACTURER} ${Build.MODEL}".trim() }

        return PhotoExifMetadata(
            latitude = latLong?.getOrNull(0),
            longitude = latLong?.getOrNull(1),
            dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
            dateTimeDigitized = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),
            dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME),
            gpsDateStamp = exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP),
            gpsTimeStamp = exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP),
            makeModel = makeModel,
            widthPx = width,
            heightPx = height,
            fileSizeBytes = fileSizeBytes,
            userComment = exif.getAttribute(ExifInterface.TAG_USER_COMMENT)
        )
    }

    fun parseExifDateTimeMillis(exif: ExifInterface): Long? {
        val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            ?: return null
        return runCatching { exifLocalDateFormat.parse(raw)?.time }.getOrNull()
    }

    fun parseExifDateStringMillis(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return runCatching { exifLocalDateFormat.parse(raw)?.time }.getOrNull()
    }
}
