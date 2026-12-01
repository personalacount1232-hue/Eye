package com.example.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Base64
import com.example.model.RedactionBox
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object PrivacyRedactor {

    private val plateLikeRegex = Regex("^(?=.*[A-Z0-9]{2,})(?=.*\\d)[A-Z0-9\\- ]{4,10}$")
    private val doxxingRegex = Regex(
        "\\b(\\d{3}[-.\\s]?\\d{3}[-.\\s]?\\d{4}|ssn|social security|home address|lives at|plate\\s*#?\\s*[a-z0-9]{4,8})\\b",
        RegexOption.IGNORE_CASE
    )

    suspend fun detectSensitiveRegions(bitmap: Bitmap): List<RedactionBox> = withContext(Dispatchers.Default) {
        val boxes = mutableListOf<RedactionBox>()
        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        val image = InputImage.fromBitmap(bitmap, 0)

        try {
            val faceOptions = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .build()
            val faceDetector = FaceDetection.getClient(faceOptions)
            val faces = faceDetector.process(image).await()
            faces.forEachIndexed { idx, face ->
                val b = face.boundingBox
                val padX = (b.width() * 0.12f) / w
                val padY = (b.height() * 0.12f) / h
                boxes.add(
                    RedactionBox(
                        id = "face_${idx}_${UUID.randomUUID().toString().take(6)}",
                        leftNorm = (b.left / w - padX).coerceIn(0f, 1f),
                        topNorm = (b.top / h - padY).coerceIn(0f, 1f),
                        rightNorm = (b.right / w + padX).coerceIn(0f, 1f),
                        bottomNorm = (b.bottom / h + padY).coerceIn(0f, 1f),
                        label = "Face",
                        enabled = true
                    )
                )
            }
            faceDetector.close()
        } catch (_: Exception) {
            // Continue gracefully if ML Kit face model is unavailable
        }

        try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val visionText = recognizer.process(image).await()
            var plateIdx = 0
            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val normalizedText = line.text.trim().uppercase()
                    val box = line.boundingBox ?: continue
                    val aspect = box.width().toFloat() / box.height().coerceAtLeast(1).toFloat()
                    if (plateLikeRegex.matches(normalizedText) && aspect in 1.3f..6.5f) {
                        val padX = (box.width() * 0.10f) / w
                        val padY = (box.height() * 0.15f) / h
                        boxes.add(
                            RedactionBox(
                                id = "plate_${plateIdx++}_${UUID.randomUUID().toString().take(6)}",
                                leftNorm = (box.left / w - padX).coerceIn(0f, 1f),
                                topNorm = (box.top / h - padY).coerceIn(0f, 1f),
                                rightNorm = (box.right / w + padX).coerceIn(0f, 1f),
                                bottomNorm = (box.bottom / h + padY).coerceIn(0f, 1f),
                                label = "Plate / ID",
                                enabled = true
                            )
                        )
                    }
                }
            }
            recognizer.close()
        } catch (_: Exception) {
            // Continue gracefully
        }

        boxes
    }

    fun renderRedactedBitmap(source: Bitmap, boxes: List<RedactionBox>): Bitmap {
        val maxDim = 760
        val scale = if (source.width > maxDim || source.height > maxDim) {
            min(maxDim.toFloat() / source.width, maxDim.toFloat() / source.height)
        } else 1f
        val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)

        val output = Bitmap.createScaledBitmap(source, targetW, targetH, true)
            .copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        for (box in boxes.filter { it.enabled }) {
            val left = (box.leftNorm * targetW).roundToInt().coerceIn(0, targetW - 1)
            val top = (box.topNorm * targetH).roundToInt().coerceIn(0, targetH - 1)
            val right = (box.rightNorm * targetW).roundToInt().coerceIn(left + 1, targetW)
            val bottom = (box.bottomNorm * targetH).roundToInt().coerceIn(top + 1, targetH)
            val regionW = right - left
            val regionH = bottom - top
            if (regionW < 4 || regionH < 4) continue

            // Irreversible pixelation + downscale-upscale blur
            val crop = Bitmap.createBitmap(output, left, top, regionW, regionH)
            val pixelW = max(3, regionW / 14)
            val pixelH = max(3, regionH / 14)
            val tiny = Bitmap.createScaledBitmap(crop, pixelW, pixelH, true)
            val pixelated = Bitmap.createScaledBitmap(tiny, regionW, regionH, false)
            canvas.drawBitmap(pixelated, null, Rect(left, top, right, bottom), paint)
            crop.recycle()
            tiny.recycle()
            pixelated.recycle()
        }
        return output
    }

    fun encodeToBase64Jpeg(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        var quality = 72
        var current = bitmap
        while (quality >= 35) {
            stream.reset()
            current.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            val encoded = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
            if (encoded.length <= 300_000) {
                return encoded
            }
            quality -= 10
        }
        val smaller = Bitmap.createScaledBitmap(
            current,
            (current.width * 0.65f).roundToInt().coerceAtLeast(160),
            (current.height * 0.65f).roundToInt().coerceAtLeast(120),
            true
        )
        stream.reset()
        smaller.compress(Bitmap.CompressFormat.JPEG, 55, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    fun decodeBase64ToBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun fuzzCoordinates(lat: Double, lon: Double): Pair<Double, Double> {
        // Quantize to ~150m grid (~0.0014 deg) + subtle offset to prevent exact address doxxing
        val step = 0.0014
        val baseLat = (lat / step).roundToInt() * step
        val baseLon = (lon / step).roundToInt() * step
        val jitterLat = (Random.nextDouble() - 0.5) * 0.0005
        val jitterLon = (Random.nextDouble() - 0.5) * 0.0005
        return Pair(
            (baseLat + jitterLat).coerceIn(-89.9, 89.9),
            (baseLon + jitterLon).coerceIn(-179.9, 179.9)
        )
    }

    fun containsDoxxingOrVigilantismPattern(text: String): Boolean =
        doxxingRegex.containsMatchIn(text)

    fun distanceMiles(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusMiles = 3958.8
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusMiles * c
    }
}
