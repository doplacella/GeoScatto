package com.example.data.banner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.BannerStyle
import com.example.data.model.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

object PhotoBannerRenderer {

    private val tileClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun applyLocationBanner(
        file: File,
        latitude: Double,
        longitude: Double,
        locationLabel: String?,
        capturedAtMillis: Long,
        bannerStyle: BannerStyle = BannerStyle.COMPLETE
    ): Boolean = withContext(Dispatchers.IO) {
        val originalExif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val orientation = originalExif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext false
        val upright = applyExifOrientation(decoded, orientation)
        if (upright !== decoded) decoded.recycle()

        val result = upright.copy(Bitmap.Config.ARGB_8888, true)
        upright.recycle()

        val mapTileBitmap = if (bannerStyle == BannerStyle.COMPLETE) {
            fetchCenteredOsmMiniMap(latitude, longitude)
        } else {
            null
        }

        val canvas = Canvas(result)
        drawMetadataBanner(
            canvas = canvas,
            width = result.width,
            height = result.height,
            mapBitmap = mapTileBitmap,
            latitude = latitude,
            longitude = longitude,
            locationLabel = locationLabel,
            capturedAtMillis = capturedAtMillis,
            bannerStyle = bannerStyle
        )
        mapTileBitmap?.recycle()

        val written = runCatching {
            FileOutputStream(file).use { out ->
                result.compress(Bitmap.CompressFormat.JPEG, 93, out)
            }
            true
        }.getOrDefault(false)
        result.recycle()

        if (written) {
            runCatching {
                val updatedExif = ExifInterface(file.absolutePath)
                updatedExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                originalExif?.getAttribute(ExifInterface.TAG_MAKE)?.let {
                    updatedExif.setAttribute(ExifInterface.TAG_MAKE, it)
                }
                originalExif?.getAttribute(ExifInterface.TAG_MODEL)?.let {
                    updatedExif.setAttribute(ExifInterface.TAG_MODEL, it)
                }
                updatedExif.saveAttributes()
            }
        }
        written
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f); matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f); matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun fetchCenteredOsmMiniMap(lat: Double, lon: Double): Bitmap? {
        val zoom = 15
        val n = (1 shl zoom).toDouble()
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val latRad = Math.toRadians(clampedLat)
        val xFloat = ((lon + 180.0) / 360.0) * n
        val yFloat = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n

        val centerTileX = floor(xFloat).toInt().coerceIn(0, (1 shl zoom) - 1)
        val centerTileY = floor(yFloat).toInt().coerceIn(0, (1 shl zoom) - 1)

        val fracX = ((xFloat - centerTileX) * 256.0).toFloat()
        val fracY = ((yFloat - centerTileY) * 256.0).toFloat()

        val tileOffsetsX = if (fracX < 128f) intArrayOf(-1, 0) else intArrayOf(0, 1)
        val tileOffsetsY = if (fracY < 128f) intArrayOf(-1, 0) else intArrayOf(0, 1)

        val mosaic = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val mosaicCanvas = Canvas(mosaic)
        mosaicCanvas.drawColor(Color.parseColor("#DCE6E2"))

        var loadedAny = false
        val maxIdx = (1 shl zoom) - 1

        for ((ix, dx) in tileOffsetsX.withIndex()) {
            for ((iy, dy) in tileOffsetsY.withIndex()) {
                val tx = ((centerTileX + dx) % (1 shl zoom) + (1 shl zoom)) % (1 shl zoom)
                val ty = (centerTileY + dy).coerceIn(0, maxIdx)
                val tileBmp = downloadOsmTile(zoom, tx, ty)
                if (tileBmp != null) {
                    loadedAny = true
                    mosaicCanvas.drawBitmap(tileBmp, ix * 256f, iy * 256f, null)
                    tileBmp.recycle()
                }
            }
        }

        val outSize = 256
        val result = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(result)

        if (loadedAny) {
            val pinInMosaicX = (if (tileOffsetsX[0] == -1) 256f else 0f) + fracX
            val pinInMosaicY = (if (tileOffsetsY[0] == -1) 256f else 0f) + fracY
            val left = (pinInMosaicX - outSize / 2f).toInt().coerceIn(0, 512 - outSize)
            val top = (pinInMosaicY - outSize / 2f).toInt().coerceIn(0, 512 - outSize)
            outCanvas.drawBitmap(
                mosaic,
                Rect(left, top, left + outSize, top + outSize),
                Rect(0, 0, outSize, outSize),
                null
            )
            mosaic.recycle()
            drawMapPin(outCanvas, pinInMosaicX - left, pinInMosaicY - top)
        } else {
            mosaic.recycle()
            drawFallbackGridMap(outCanvas, outSize)
        }

        return result
    }

    private fun downloadOsmTile(z: Int, x: Int, y: Int): Bitmap? {
        return runCatching {
            val request = Request.Builder()
                .url("https://tile.openstreetmap.org/$z/$x/$y.png")
                .header("User-Agent", "GeoScattoAndroid/1.0 (https://openstreetmap.org)")
                .build()
            tileClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bytes = response.body?.bytes() ?: return@use null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    private fun drawFallbackGridMap(canvas: Canvas, size: Int) {
        canvas.drawColor(Color.parseColor("#E3EAE6"))
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BACBC4")
            strokeWidth = 2f
        }
        val step = size / 4f
        for (i in 1..3) {
            canvas.drawLine(i * step, 0f, i * step, size.toFloat(), gridPaint)
            canvas.drawLine(0f, i * step, size.toFloat(), i * step, gridPaint)
        }
        val roadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 8f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(0f, size * 0.65f, size.toFloat(), size * 0.3f, roadPaint)
        canvas.drawLine(size * 0.35f, 0f, size * 0.72f, size.toFloat(), roadPaint)
        drawMapPin(canvas, size / 2f, size / 2f)
    }

    private fun drawMapPin(canvas: Canvas, cx: Float, cy: Float) {
        val pinColor = Color.parseColor("#0F5257")
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pinColor
            alpha = 70
        }
        canvas.drawCircle(cx, cy, 24f, haloPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        }
        canvas.drawCircle(cx, cy, 13f, borderPaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pinColor
        }
        canvas.drawCircle(cx, cy, 9.5f, dotPaint)
    }

    private fun drawMetadataBanner(
        canvas: Canvas,
        width: Int,
        height: Int,
        mapBitmap: Bitmap?,
        latitude: Double,
        longitude: Double,
        locationLabel: String?,
        capturedAtMillis: Long,
        bannerStyle: BannerStyle
    ) {
        val minDim = min(width, height).toFloat()
        val margin = max(16f, minDim * 0.025f)
        val heightFactor = when (bannerStyle) {
            BannerStyle.COMPLETE -> 0.24f
            BannerStyle.SIMPLE -> 0.19f
            BannerStyle.MINIMAL -> 0.15f
        }
        val minBannerHeight = when (bannerStyle) {
            BannerStyle.COMPLETE -> 140f
            BannerStyle.SIMPLE -> 114f
            BannerStyle.MINIMAL -> 92f
        }
        val bannerHeight = max(minBannerHeight, min(height * 0.21f, minDim * heightFactor))
        val bannerRect = RectF(
            margin,
            height - margin - bannerHeight,
            width - margin,
            height - margin
        )
        val cornerRadius = max(14f, bannerHeight * 0.12f)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(214, 14, 21, 24)
        }
        canvas.drawRoundRect(bannerRect, cornerRadius, cornerRadius, bgPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.5f, minDim * 0.0022f)
            color = Color.argb(85, 255, 255, 255)
        }
        canvas.drawRoundRect(bannerRect, cornerRadius, cornerRadius, strokePaint)

        val innerPad = bannerHeight * 0.12f
        val contentTop = bannerRect.top + innerPad
        val contentBottom = bannerRect.bottom - innerPad

        val textLeft = if (bannerStyle == BannerStyle.COMPLETE && mapBitmap != null) {
            val mapSize = bannerHeight - innerPad * 2f
            val mapRect = RectF(
                bannerRect.left + innerPad,
                contentTop,
                bannerRect.left + innerPad + mapSize,
                contentBottom
            )
            val saveCount = canvas.save()
            val clipPath = Path().apply {
                addRoundRect(mapRect, cornerRadius * 0.72f, cornerRadius * 0.72f, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
            canvas.drawBitmap(
                mapBitmap,
                Rect(0, 0, mapBitmap.width, mapBitmap.height),
                mapRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restoreToCount(saveCount)

            val mapBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1.5f, minDim * 0.002f)
                color = Color.argb(140, 255, 255, 255)
            }
            canvas.drawRoundRect(mapRect, cornerRadius * 0.72f, cornerRadius * 0.72f, mapBorder)
            mapRect.right + innerPad * 1.15f
        } else {
            bannerRect.left + innerPad * 1.25f
        }

        val textRight = bannerRect.right - innerPad * 1.15f
        val availableTextWidth = (textRight - textLeft).coerceAtLeast(100f)

        // Clean GeoScatto GPS badge
        val badgeHeight = when (bannerStyle) {
            BannerStyle.COMPLETE -> bannerHeight * 0.21f
            BannerStyle.SIMPLE -> bannerHeight * 0.24f
            BannerStyle.MINIMAL -> bannerHeight * 0.28f
        }
        val badgeTextSize = badgeHeight * 0.56f
        val badgeText = "GEOSCATTO GPS"
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F5257")
        }
        val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = badgeTextSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val badgeTextWidth = badgeTextPaint.measureText(badgeText)
        val badgePadH = badgeHeight * 0.48f
        val badgeRect = RectF(
            textLeft,
            contentTop,
            min(textRight, textLeft + badgeTextWidth + badgePadH * 2f),
            contentTop + badgeHeight
        )
        canvas.drawRoundRect(badgeRect, badgeHeight / 2f, badgeHeight / 2f, badgePaint)
        val badgeBaseline = badgeRect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
        canvas.drawText(badgeText, badgeRect.left + badgePadH, badgeBaseline, badgeTextPaint)

        val geoPoint = GeoPoint(latitude, longitude)
        val coordText = "${geoPoint.formatLat()}  •  ${geoPoint.formatLon()}"
        val dateText = SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.ITALIAN)
            .format(Date(capturedAtMillis))

        if (bannerStyle == BannerStyle.MINIMAL) {
            val coordSize = bannerHeight * 0.23f
            val coordPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#BDECEF")
                textSize = coordSize
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val ellipsizedCoord = TextUtils.ellipsize(
                coordText,
                coordPaint,
                availableTextWidth,
                TextUtils.TruncateAt.END
            ).toString()
            val coordBaseline = badgeRect.bottom + bannerHeight * 0.29f
            canvas.drawText(ellipsizedCoord, textLeft, coordBaseline, coordPaint)

            val dateSize = bannerHeight * 0.20f
            val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(220, 232, 236, 238)
                textSize = dateSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val dateBaseline = min(contentBottom - datePaint.descent(), coordBaseline + bannerHeight * 0.27f)
            canvas.drawText(dateText, textLeft, dateBaseline, datePaint)
            return
        }

        // Address line (COMPLETE & SIMPLE)
        val addressSize = if (bannerStyle == BannerStyle.COMPLETE) bannerHeight * 0.195f else bannerHeight * 0.21f
        val addressPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = addressSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val rawAddress = locationLabel?.takeIf { it.isNotBlank() } ?: "Posizione geografica"
        val ellipsizedAddress = TextUtils.ellipsize(
            rawAddress,
            addressPaint,
            availableTextWidth,
            TextUtils.TruncateAt.END
        ).toString()
        val addressBaseline = badgeRect.bottom + bannerHeight * (if (bannerStyle == BannerStyle.COMPLETE) 0.23f else 0.25f)
        canvas.drawText(ellipsizedAddress, textLeft, addressBaseline, addressPaint)

        // Coordinates line
        val coordSize = if (bannerStyle == BannerStyle.COMPLETE) bannerHeight * 0.165f else bannerHeight * 0.18f
        val coordPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BDECEF")
            textSize = coordSize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val ellipsizedCoord = TextUtils.ellipsize(
            coordText,
            coordPaint,
            availableTextWidth,
            TextUtils.TruncateAt.END
        ).toString()
        val coordBaseline = addressBaseline + bannerHeight * (if (bannerStyle == BannerStyle.COMPLETE) 0.21f else 0.23f)
        canvas.drawText(ellipsizedCoord, textLeft, coordBaseline, coordPaint)

        // Date / Time line
        val dateSize = if (bannerStyle == BannerStyle.COMPLETE) bannerHeight * 0.155f else bannerHeight * 0.17f
        val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 232, 236, 238)
            textSize = dateSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val dateBaseline = min(contentBottom - datePaint.descent(), coordBaseline + bannerHeight * (if (bannerStyle == BannerStyle.COMPLETE) 0.20f else 0.21f))
        canvas.drawText(dateText, textLeft, dateBaseline, datePaint)
    }
}
