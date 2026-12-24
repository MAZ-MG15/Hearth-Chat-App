package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

enum class AnimeStickerStyle(
    val id: String,
    val label: String,
    val promptCue: String
) {
    GHIBLI(
        id = "ghibli",
        label = "Soft Studio",
        promptCue = "warm hand-painted Japanese animated film style, soft golden lighting, gentle expressive eyes, cozy pastel palette"
    ),
    CHIBI(
        id = "chibi",
        label = "Chibi Cute",
        promptCue = "adorable chibi anime sticker style with cute rounded proportions, sparkling expressive eyes, clean bold ink linework"
    ),
    PASTEL(
        id = "pastel",
        label = "Pastel Manga",
        promptCue = "modern pastel shojo manga illustration style, soft cel shading, dreamy delicate highlights, gentle comforting mood"
    ),
    WATERCOLOR(
        id = "watercolor",
        label = "Ink Wash",
        promptCue = "delicate anime watercolor sticker aesthetic, textured soft brush strokes, warm amber and sage tones, charming hand-drawn feel"
    )
}

sealed interface StickerGenState {
    data object Idle : StickerGenState
    data object Generating : StickerGenState
    data class Ready(val bitmap: Bitmap, val style: AnimeStickerStyle) : StickerGenState
    data class Error(val message: String) : StickerGenState
}

/**
 * Transforms real camera captures or photos into charming anime-style stickers using
 * Firebase AI Logic (gemini-nano-banana-2.1). Never returns fake fallback art on error.
 */
class AnimeStickerGenerator {

    private val model: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    suspend fun transformToAnimeSticker(
        sourceBitmap: Bitmap,
        style: AnimeStickerStyle
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            val scaledInput = scaleDown(sourceBitmap, maxDim = 768)
            val instruction = buildString {
                append("Transform this photo into a charming, expressive die-cut anime sticker of the exact person, face, pose, or activity shown. ")
                append("Art style: ${style.promptCue}. ")
                append("Add a neat crisp thick white sticker border around the subject and keep the background a clean solid soft warm cream (#F7F3EB). ")
                append("Preserve the person's genuine expression and mood so it feels personal and heartwarming. ")
                append("Square centered composition, no text, no watermarks, no extra frames.")
            }

            val bitmap = withTimeout(60_000L) {
                val response = model.generateContent(
                    content {
                        image(scaledInput)
                        text(instruction)
                    }
                )
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()
                    ?.image
            }

            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("No sticker image was returned. Try capturing a clearer photo."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Anime sticker generation timed out after 60s", e)
            Result.failure(IllegalStateException("Sticker creation timed out. Please try again in a moment."))
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Anime sticker quota exceeded", e)
            Result.failure(IllegalStateException("Image generation quota reached. Please try again later or check Firebase billing."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Anime sticker generation failed", e)
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "AnimeStickerGen"

        fun scaleDown(bitmap: Bitmap, maxDim: Int): Bitmap {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= maxDim && h <= maxDim) return bitmap
            val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
            val targetW = (w * ratio).toInt().coerceAtLeast(1)
            val targetH = (h * ratio).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }

        fun centerCropSquare(bitmap: Bitmap, size: Int): Bitmap {
            val side = minOf(bitmap.width, bitmap.height)
            val x = (bitmap.width - side) / 2
            val y = (bitmap.height - side) / 2
            val cropped = Bitmap.createBitmap(bitmap, x, y, side, side)
            return if (side == size) cropped else Bitmap.createScaledBitmap(cropped, size, size, true)
        }

        /**
         * Encodes a compact square JPEG thumbnail as Base64 for avatars or E2EE encrypted stickers.
         */
        fun encodeCompactJpegB64(bitmap: Bitmap, targetSize: Int, quality: Int): String {
            val sq = centerCropSquare(bitmap, targetSize)
            val out = ByteArrayOutputStream()
            sq.compress(Bitmap.CompressFormat.JPEG, quality, out)
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }

        /**
         * Adaptively encodes a square sticker JPEG Base64 string guaranteed to fit comfortably
         * inside an AES-256-GCM encrypted Firestore message (< 120,000 ciphertext Base64 chars).
         */
        fun encodeStickerForE2ee(bitmap: Bitmap): String {
            val attempts = listOf(
                360 to 72,
                320 to 65,
                280 to 58,
                240 to 50
            )
            for ((size, quality) in attempts) {
                val encoded = encodeCompactJpegB64(bitmap, size, quality)
                if (encoded.length <= 60_000) return encoded
            }
            return encodeCompactJpegB64(bitmap, 200, 44)
        }

        fun decodeB64Bitmap(b64: String): Bitmap? {
            if (b64.isBlank()) return null
            return runCatching {
                val bytes = Base64.decode(b64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }
}
