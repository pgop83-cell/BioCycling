package com.biocycling.app.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import kotlin.math.max

/** Lee los fotogramas de un vídeo en orden, ya girados y reducidos. */
object VideoFrames {
    private const val MAX_SIDE = 960

    /**
     * Entrega un fotograma cada [stepMs] como máximo, hasta [maxMs]. [onFrame] recibe el tiempo,
     * la imagen y el avance de 0 a 1.
     */
    fun read(context: Context, uri: Uri, stepMs: Long, maxMs: Long, onFrame: (Long, Bitmap, Float) -> Unit) {
        var delivered = 0
        try {
            decode(context, uri, stepMs, maxMs) { t, b, p -> delivered++; onFrame(t, b, p) }
        } catch (e: Exception) {
            // Algunos códecs no entregan YUV estándar (por ejemplo HDR). El lector del sistema es más lento pero los admite.
            if (delivered > 0 || e is kotlin.coroutines.cancellation.CancellationException) throw e
            Log.w("VideoFrames", "Decodificación directa no disponible, uso el lector del sistema", e)
            retrieve(context, uri, stepMs, maxMs, onFrame)
        }
    }

    private fun decode(context: Context, uri: Uri, stepMs: Long, maxMs: Long, onFrame: (Long, Bitmap, Float) -> Unit) {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?: error("El archivo no tiene vídeo")
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
            val duration = (if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000 else maxMs).coerceIn(1, maxMs)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var first = -1L
            var next = 0L
            var idle = 0
            while (true) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(checkNotNull(codec.getInputBuffer(i)), 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o < 0) {
                    if (o == MediaCodec.INFO_TRY_AGAIN_LATER && ++idle > 500) error("El decodificador no responde")
                    continue
                }
                idle = 0
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                if (info.size > 0) {
                    if (first < 0) first = info.presentationTimeUs
                    val t = (info.presentationTimeUs - first) / 1000
                    if (t > maxMs) {
                        codec.releaseOutputBuffer(o, false)
                        return
                    }
                    if (t >= next) {
                        val image = codec.getOutputImage(o) ?: error("Sin imagen")
                        val bmp = image.use { toBitmap(it) }.rotated(rotation)
                        next = max(next + stepMs, t + stepMs / 2)
                        codec.releaseOutputBuffer(o, false)
                        onFrame(t, bmp, (t.toFloat() / duration).coerceAtMost(1f))
                        if (end) return
                        continue
                    }
                }
                codec.releaseOutputBuffer(o, false)
                if (end) return
            }
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            ex.release()
        }
    }

    /** YUV 4:2:0 a RGB, saltando píxeles para reducir el tamaño. */
    private fun toBitmap(img: Image): Bitmap {
        require(img.format == ImageFormat.YUV_420_888) { "Formato ${img.format}" }
        val crop = img.cropRect
        val step = max(1, (max(crop.width(), crop.height()) + MAX_SIDE - 1) / MAX_SIDE)
        val w = crop.width() / step
        val h = crop.height() / step
        val (yp, up, vp) = img.planes
        val y = yp.buffer
        val u = up.buffer
        val v = vp.buffer
        val out = IntArray(w * h)
        for (r in 0 until h) {
            val sy = crop.top + r * step
            val yRow = sy * yp.rowStride
            val cRow = (sy / 2) * up.rowStride
            val vRow = (sy / 2) * vp.rowStride
            for (c in 0 until w) {
                val sx = crop.left + c * step
                val yy = 1192 * max(0, (y.get(yRow + sx * yp.pixelStride).toInt() and 0xFF) - 16)
                val uu = (u.get(cRow + (sx / 2) * up.pixelStride).toInt() and 0xFF) - 128
                val vv = (v.get(vRow + (sx / 2) * vp.pixelStride).toInt() and 0xFF) - 128
                val rr = ((yy + 1836 * vv) shr 10).coerceIn(0, 255)
                val gg = ((yy - 547 * vv - 218 * uu) shr 10).coerceIn(0, 255)
                val bb = ((yy + 2165 * uu) shr 10).coerceIn(0, 255)
                out[r * w + c] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun retrieve(context: Context, uri: Uri, stepMs: Long, maxMs: Long, onFrame: (Long, Bitmap, Float) -> Unit) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val total = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0).coerceAtMost(maxMs)
            var t = 0L
            while (t < total) {
                val b = r.getScaledFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST, MAX_SIDE, MAX_SIDE)
                if (b != null) onFrame(t, b.copy(Bitmap.Config.ARGB_8888, false), t.toFloat() / total)
                t += stepMs
            }
        } finally {
            r.release()
        }
    }
}
