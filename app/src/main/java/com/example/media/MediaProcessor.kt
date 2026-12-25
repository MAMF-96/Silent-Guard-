package com.example.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

enum class PhotoFilter {
    NONE,
    MONOCHROME,
    SEPIA,
    CYBER_CYAN,
    NIGHT_VISION,
    VIVID_CONTRAST
}

enum class CropAspectRatio(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE_1_1("1:1", 1.0f),
    PHOTO_4_3("4:3", 4f / 3f),
    WIDE_16_9("16:9", 16f / 9f)
}

data class PhotoEditOptions(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val cropRatio: CropAspectRatio = CropAspectRatio.ORIGINAL,
    val filter: PhotoFilter = PhotoFilter.NONE,
    val brightness: Float = 0f, // -100f to +100f
    val contrast: Float = 1.0f,  // 0.5f to 2.0f
    val saturation: Float = 1.0f, // 0.0f to 2.0f
    val overlayText: String? = null
)

object MediaProcessor {
    private const val TAG = "MediaProcessor"
    private const val DEFAULT_BUFFER_SIZE = 1024 * 1024 // 1 MB
    private const val MAX_EDIT_DIMENSION = 5000

    /** Maps [MediaExtractor] sample flags to [MediaCodec] buffer flags; the bit values differ. */
    private fun Int.toBufferFlags(): Int {
        var flags = 0
        if (this and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if (this and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return flags
    }

    /**
     * Decodes [file], subsampled so that its longest side is at most [maxDimension] pixels.
     * Returns null if the file cannot be decoded. Blocking.
     */
    fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / sample > maxDimension) sample *= 2
        return try {
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Not enough memory to decode image", e)
            null
        }
    }

    /**
     * Losslessly trims an MP4 video file between [startMs] and [endMs] using MediaExtractor and MediaMuxer.
     * Optionally mutes (drops) the audio track.
     * Original file is untouched.
     */
    suspend fun trimVideo(
        sourceFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        muteAudio: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            Log.e(TAG, "Source file does not exist or is empty")
            return@withContext false
        }

        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null

        try {
            extractor = MediaExtractor().apply {
                setDataSource(sourceFile.absolutePath)
            }

            val trackCount = extractor.trackCount
            var videoTrackIndex = -1
            var audioTrackIndex = -1

            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") && videoTrackIndex == -1) {
                    videoTrackIndex = i
                } else if (mime.startsWith("audio/") && audioTrackIndex == -1 && !muteAudio) {
                    audioTrackIndex = i
                }
            }

            if (videoTrackIndex == -1) {
                Log.e(TAG, "No video track found")
                return@withContext false
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // Extract orientation from metadata retriever to preserve correct video orientation
            try {
                val retriever = MediaMetadataRetriever().apply {
                    setDataSource(sourceFile.absolutePath)
                }
                val rotationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                val rotation = rotationStr?.toIntOrNull() ?: 0
                muxer.setOrientationHint(rotation)
                retriever.release()
            } catch (e: Exception) {
                Log.w(TAG, "Could not set orientation hint", e)
            }

            val muxerTrackMap = mutableMapOf<Int, Int>()

            val videoFormat = extractor.getTrackFormat(videoTrackIndex)
            val muxerVideoTrack = muxer.addTrack(videoFormat)
            muxerTrackMap[videoTrackIndex] = muxerVideoTrack

            if (audioTrackIndex != -1) {
                val audioFormat = extractor.getTrackFormat(audioTrackIndex)
                val muxerAudioTrack = muxer.addTrack(audioFormat)
                muxerTrackMap[audioTrackIndex] = muxerAudioTrack
            }

            muxer.start()

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L

            val buffer = ByteBuffer.allocateDirect(DEFAULT_BUFFER_SIZE)
            val bufferInfo = MediaCodec.BufferInfo()

            // Process video track first
            extractor.selectTrack(videoTrackIndex)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            var firstVideoSampleTimeUs = -1L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val sampleTime = extractor.sampleTime
                if (sampleTime > endUs) break

                if (sampleTime >= startUs) {
                    if (firstVideoSampleTimeUs == -1L) {
                        firstVideoSampleTimeUs = sampleTime
                    }

                    bufferInfo.offset = 0
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = (sampleTime - firstVideoSampleTimeUs).coerceAtLeast(0L)
                    bufferInfo.flags = extractor.sampleFlags.toBufferFlags()

                    muxer.writeSampleData(muxerVideoTrack, buffer, bufferInfo)
                }

                extractor.advance()
            }

            extractor.unselectTrack(videoTrackIndex)

            // Process audio track if available and not muted
            if (audioTrackIndex != -1) {
                extractor.selectTrack(audioTrackIndex)
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

                var firstAudioSampleTimeUs = -1L

                while (true) {
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break

                    val sampleTime = extractor.sampleTime
                    if (sampleTime > endUs) break

                    if (sampleTime >= startUs) {
                        if (firstAudioSampleTimeUs == -1L) {
                            firstAudioSampleTimeUs = sampleTime
                        }

                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = (sampleTime - firstAudioSampleTimeUs).coerceAtLeast(0L)
                        bufferInfo.flags = extractor.sampleFlags.toBufferFlags()

                        val muxerAudioTrack = muxerTrackMap[audioTrackIndex] ?: continue
                        muxer.writeSampleData(muxerAudioTrack, buffer, bufferInfo)
                    }

                    extractor.advance()
                }

                extractor.unselectTrack(audioTrackIndex)
            }

            true
        } catch (e: Exception) {
            Log.e(TAG, "Error trimming video", e)
            if (outputFile.exists()) {
                outputFile.delete()
            }
            false
        } finally {
            try {
                extractor?.release()
            } catch (_: Exception) {}
            try {
                muxer?.stop()
            } catch (_: Exception) {
                // stop() throws if the muxer never started or wrote no samples
            } finally {
                try { muxer?.release() } catch (_: Exception) {}
            }
        }
    }

    /**
     * Losslessly trims an audio file (e.g. .m4a / AAC) between [startMs] and [endMs].
     * Original file is untouched.
     */
    suspend fun trimAudio(
        sourceFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            Log.e(TAG, "Source audio file does not exist")
            return@withContext false
        }

        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null

        try {
            extractor = MediaExtractor().apply {
                setDataSource(sourceFile.absolutePath)
            }

            var audioTrackIndex = -1
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    break
                }
            }

            if (audioTrackIndex == -1) {
                Log.e(TAG, "No audio track found")
                return@withContext false
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val audioFormat = extractor.getTrackFormat(audioTrackIndex)
            val muxerAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L

            val buffer = ByteBuffer.allocateDirect(DEFAULT_BUFFER_SIZE)
            val bufferInfo = MediaCodec.BufferInfo()

            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            var firstSampleTimeUs = -1L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val sampleTime = extractor.sampleTime
                if (sampleTime > endUs) break

                if (sampleTime >= startUs) {
                    if (firstSampleTimeUs == -1L) {
                        firstSampleTimeUs = sampleTime
                    }

                    bufferInfo.offset = 0
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = (sampleTime - firstSampleTimeUs).coerceAtLeast(0L)
                    bufferInfo.flags = extractor.sampleFlags.toBufferFlags()

                    muxer.writeSampleData(muxerAudioTrack, buffer, bufferInfo)
                }

                extractor.advance()
            }

            true
        } catch (e: Exception) {
            Log.e(TAG, "Error trimming audio", e)
            if (outputFile.exists()) {
                outputFile.delete()
            }
            false
        } finally {
            try {
                extractor?.release()
            } catch (_: Exception) {}
            try {
                muxer?.stop()
            } catch (_: Exception) {
                // stop() throws if the muxer never started or wrote no samples
            } finally {
                try { muxer?.release() } catch (_: Exception) {}
            }
        }
    }

    /**
     * Applies crop, rotation, flip, color filters, and watermark overlay to a photo.
     * Writes out high quality JPEG to [outputFile].
     * Original file is untouched.
     */
    suspend fun editPhoto(
        sourceFile: File,
        outputFile: File,
        options: PhotoEditOptions
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false

        try {
            var bitmap = decodeSampledBitmap(sourceFile, MAX_EDIT_DIMENSION) ?: return@withContext false

            // 0. Bake the EXIF orientation into the pixels so edits are not applied to a sideways image
            bitmap = applyMatrix(bitmap, readExifMatrix(sourceFile))

            // 1. Apply Aspect Ratio Crop if requested
            if (options.cropRatio.ratio != null) {
                val targetRatio = options.cropRatio.ratio!!
                val currentRatio = bitmap.width.toFloat() / bitmap.height.toFloat()

                val cropWidth: Int
                val cropHeight: Int
                val cropX: Int
                val cropY: Int

                if (currentRatio > targetRatio) {
                    cropHeight = bitmap.height
                    cropWidth = (cropHeight * targetRatio).toInt().coerceAtMost(bitmap.width)
                    cropX = (bitmap.width - cropWidth) / 2
                    cropY = 0
                } else {
                    cropWidth = bitmap.width
                    cropHeight = (cropWidth / targetRatio).toInt().coerceAtMost(bitmap.height)
                    cropX = 0
                    cropY = (bitmap.height - cropHeight) / 2
                }

                val cropped = Bitmap.createBitmap(bitmap, cropX, cropY, cropWidth, cropHeight)
                if (cropped != bitmap) {
                    bitmap.recycle()
                    bitmap = cropped
                }
            }

            // 2. Apply Rotation & Horizontal Flip Matrix
            val matrix = Matrix()
            if (options.rotationDegrees != 0) {
                matrix.postRotate(options.rotationDegrees.toFloat())
            }
            if (options.flipHorizontal) {
                matrix.postScale(-1f, 1f)
            }

            if (options.rotationDegrees != 0 || options.flipHorizontal) {
                val transformed = Bitmap.createBitmap(
                    bitmap,
                    0,
                    0,
                    bitmap.width,
                    bitmap.height,
                    matrix,
                    true
                )
                if (transformed != bitmap) {
                    bitmap.recycle()
                    bitmap = transformed
                }
            }

            // 3. Apply ColorMatrix (Brightness, Contrast, Saturation & Filters)
            val colorMatrix = ColorMatrix()

            // Base adjustments
            if (options.saturation != 1.0f) {
                colorMatrix.setSaturation(options.saturation)
            }

            if (options.contrast != 1.0f || options.brightness != 0f) {
                val scale = options.contrast
                val translate = options.brightness + (1f - scale) * 128f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        scale, 0f, 0f, 0f, translate,
                        0f, scale, 0f, 0f, translate,
                        0f, 0f, scale, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                colorMatrix.postConcat(contrastMatrix)
            }

            // Presets
            when (options.filter) {
                PhotoFilter.MONOCHROME -> {
                    val monoMatrix = ColorMatrix()
                    monoMatrix.setSaturation(0f)
                    colorMatrix.postConcat(monoMatrix)
                }
                PhotoFilter.SEPIA -> {
                    val sepiaMatrix = ColorMatrix(
                        floatArrayOf(
                            0.393f, 0.769f, 0.189f, 0f, 0f,
                            0.349f, 0.686f, 0.168f, 0f, 0f,
                            0.272f, 0.534f, 0.131f, 0f, 0f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    colorMatrix.postConcat(sepiaMatrix)
                }
                PhotoFilter.CYBER_CYAN -> {
                    val cyanMatrix = ColorMatrix(
                        floatArrayOf(
                            0.2f, 0.5f, 0.3f, 0f, -20f,
                            0.1f, 1.2f, 0.2f, 0f, 30f,
                            0.1f, 0.4f, 1.3f, 0f, 40f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    colorMatrix.postConcat(cyanMatrix)
                }
                PhotoFilter.NIGHT_VISION -> {
                    val greenMatrix = ColorMatrix(
                        floatArrayOf(
                            0.1f, 0.1f, 0.1f, 0f, -30f,
                            0.4f, 1.4f, 0.4f, 0f, 40f,
                            0.1f, 0.1f, 0.1f, 0f, -30f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    colorMatrix.postConcat(greenMatrix)
                }
                PhotoFilter.VIVID_CONTRAST -> {
                    val vividMatrix = ColorMatrix()
                    vividMatrix.setSaturation(1.6f)
                    val contrastMatrix = ColorMatrix(
                        floatArrayOf(
                            1.3f, 0f, 0f, 0f, -20f,
                            0f, 1.3f, 0f, 0f, -20f,
                            0f, 0f, 1.3f, 0f, -20f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    colorMatrix.postConcat(vividMatrix)
                    colorMatrix.postConcat(contrastMatrix)
                }
                PhotoFilter.NONE -> {}
            }

            // Render filtered bitmap onto canvas
            val filteredBitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(filteredBitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(colorMatrix)
            }
            canvas.drawBitmap(bitmap, 0f, 0f, paint)

            // 4. Overlay Text / Watermark if configured
            if (!options.overlayText.isNullOrBlank()) {
                val text = options.overlayText
                val textSize = (filteredBitmap.height * 0.035f).coerceIn(24f, 72f)
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    this.textSize = textSize
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setShadowLayer(4f, 2f, 2f, Color.BLACK)
                }

                val bounds = Rect()
                textPaint.getTextBounds(text, 0, text.length, bounds)

                val margin = (filteredBitmap.height * 0.025f).coerceIn(16f, 48f)
                val x = filteredBitmap.width - bounds.width() - margin
                val y = filteredBitmap.height - margin

                // Draw subtle dark background pill behind watermark for readability
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(160, 0, 0, 0)
                }
                val pillPadding = 12f
                canvas.drawRoundRect(
                    x - pillPadding,
                    y - bounds.height() - pillPadding,
                    x + bounds.width() + pillPadding,
                    y + pillPadding,
                    8f,
                    8f,
                    bgPaint
                )
                canvas.drawText(text, x, y, textPaint)
            }

            // Save output to file with 95% JPEG quality
            FileOutputStream(outputFile).use { out ->
                filteredBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }

            bitmap.recycle()
            filteredBitmap.recycle()
            true
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Not enough memory to edit photo", e)
            outputFile.delete()
            false
        } catch (e: Exception) {
            Log.e(TAG, "Error editing photo", e)
            if (outputFile.exists()) {
                outputFile.delete()
            }
            false
        }
    }

    /** Returns a matrix that applies the file's EXIF orientation, or null when no transform is needed. */
    internal fun readExifMatrix(file: File): Matrix? = exifMatrix { ExifInterface(file.absolutePath) }

    /** Same as [readExifMatrix] for an image held in memory. */
    internal fun readExifMatrix(bytes: ByteArray): Matrix? =
        exifMatrix { ExifInterface(ByteArrayInputStream(bytes)) }

    /** Returns [bitmap] transformed by [matrix], recycling the source if a new bitmap was made. */
    internal fun applyMatrix(bitmap: Bitmap, matrix: Matrix?): Bitmap {
        if (matrix == null) return bitmap
        val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (oriented != bitmap) bitmap.recycle()
        return oriented
    }

    private fun exifMatrix(open: () -> ExifInterface): Matrix? {
        return try {
            val orientation = open().getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    m.postRotate(90f)
                    m.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    m.postRotate(270f)
                    m.postScale(-1f, 1f)
                }
                else -> return null
            }
            m
        } catch (e: Exception) {
            Log.w(TAG, "Could not read EXIF orientation", e)
            null
        }
    }
}
