package com.asif.videomaster

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import java.io.File
import java.nio.ByteBuffer

/**
 * Free, fully on-device storyboard-to-video renderer.
 * It creates a simple animated title/storyboard video; it is not generative AI.
 */
object LocalVideoRenderer {
    private const val WIDTH = 720
    private const val HEIGHT = 1280
    private const val FPS = 24
    private const val SCENE_SECONDS = 10
    private const val MIME = "video/avc"

    fun render(plan: String, output: File, logoBitmap: Bitmap?, progress: (Int) -> Unit) {
        val codec = MediaCodec.createEncoderByType(MIME)
        var muxer: MediaMuxer? = null
        var inputSurface: Surface? = null
        var muxerStarted = false
        var trackIndex = -1
        try {
            val format = MediaFormat.createVideoFormat(MIME, WIDTH, HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = codec.createInputSurface()
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(0)

            val fallbackScenes = listOf(
                "গল্পের শুরু" to "আজকের গল্পে আছে নতুন এক মজার ঘটনা!",
                "চরিত্র পরিচয়" to "দুই বন্ধু হাজির হয়েছে এক নতুন অভিযানে।",
                "মূল ঘটনা" to "হঠাৎ করেই ঘটল অপ্রত্যাশিত কাণ্ড!",
                "মজার মোড়" to "সবাই অবাক—এমনটা কেউ ভাবেনি!",
                "শেষ কথা" to "ভালো লাগলে লাইক ও সাবস্ক্রাইব করো!"
            )
            val planLines = plan.lineSequence().map { it.trim() }.toList()
            val parsedScenes = planLines.indices.filter { planLines[it].startsWith("দৃশ্য") }.mapNotNull { i ->
                val heading = planLines[i].substringAfter("—", planLines[i]).trim()
                val narration = planLines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("দৃশ্য") && !it.startsWith("মান যাচাই") }
                if (narration == null) null else heading to narration
            }
            val scenes = if (parsedScenes.size >= 5) parsedScenes.take(5) else fallbackScenes
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            val totalFrames = scenes.size * SCENE_SECONDS * FPS
            val storyTitle = plan.lineSequence().firstOrNull { it.startsWith("গল্পের বিষয়:") }
                ?.substringAfter(":")?.trim().orEmpty().ifBlank { "একটি মজার বাংলা কার্টুন গল্প" }
            var frame = 0
            scenes.forEachIndexed { sceneIndex, scene ->
                repeat(SCENE_SECONDS * FPS) { localFrame ->
                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        drawScene(canvas, sceneIndex, scene.first, scene.second, storyTitle, paint, localFrame, logoBitmap)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                    frame++
                    progress((frame * 85 / totalFrames).coerceIn(1, 85))
                    drain(codec, muxer, false) { index -> if (!muxerStarted) { trackIndex = index; muxer!!.start(); muxerStarted = true } }
                    Thread.sleep(1000L / FPS)
                }
            }
            codec.signalEndOfInputStream()
            drain(codec, muxer, true) { index -> if (!muxerStarted) { trackIndex = index; muxer!!.start(); muxerStarted = true } }
            progress(100)
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            inputSurface?.release()
            try { muxer?.stop() } catch (_: Exception) {}
            muxer?.release()
        }
    }

    // Clean animation-only frames: absolutely no text, captions, logos, labels or watermarks.
    private fun drawScene(canvas: Canvas, index: Int, heading: String, line: String, storyTitle: String, paint: Paint, frame: Int, logoBitmap: Bitmap?) {
        val palettes = arrayOf(
            intArrayOf(0xFF78C7F2.toInt(), 0xFFDAF3FF.toInt()),
            intArrayOf(0xFFFFC6A5.toInt(), 0xFFFFE8B8.toInt()),
            intArrayOf(0xFF8ED6B5.toInt(), 0xFFE3F6C8.toInt()),
            intArrayOf(0xFF9B9DEB.toInt(), 0xFFE8D9FF.toInt()),
            intArrayOf(0xFFFFB6C8.toInt(), 0xFFFFE0D2.toInt())
        )
        val colors = palettes[index % palettes.size]
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), colors[0], colors[1], android.graphics.Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bg)

        // Sun and drifting clouds create a changing, text-free cartoon environment.
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE28A.toInt() }
        canvas.drawCircle(590f, 155f, 66f, sun)
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xEFFFFFFF.toInt() }
        val cloudX = ((frame * 1.1f) % 900f) - 100f
        canvas.drawCircle(cloudX, 270f, 42f, cloud)
        canvas.drawCircle(cloudX + 48f, 250f, 55f, cloud)
        canvas.drawCircle(cloudX + 100f, 275f, 39f, cloud)
        canvas.drawRoundRect(cloudX - 5f, 265f, cloudX + 105f, 310f, 22f, 22f, cloud)

        // Rolling green ground; no text is drawn anywhere in the exported frame.
        val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5EAD73.toInt() }
        canvas.drawOval(-130f, 900f, 850f, 1390f, ground)
        val ground2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF438B60.toInt() }
        canvas.drawOval(250f, 1030f, 930f, 1450f, ground2)

        val bob = (kotlin.math.sin(frame * 0.18) * 18f).toFloat()
        val walk = (kotlin.math.sin(frame * 0.12) * 12f).toFloat()
        drawCharacter(canvas, WIDTH * 0.34f + walk, 545f + bob, 0xFFFFC857.toInt(), frame, index % 2 == 0)
        drawCharacter(canvas, WIDTH * 0.67f - walk, 545f - bob, 0xFF80D8FF.toInt(), frame + 12, index % 2 != 0)
        drawChannelLogo(canvas, logoBitmap)
    }

    private fun drawChannelLogo(canvas: Canvas, photo: Bitmap?) {
        val left = 22f
        val top = 22f
        val width = 250f
        val height = 82f
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC101827.toInt() }
        canvas.drawRoundRect(left, top, left + width, top + height, 24f, 24f, panel)
        val cx = left + 42f
        val cy = top + 41f
        val circle = Paint(Paint.ANTI_ALIAS_FLAG)
        if (photo != null && !photo.isRecycled) {
            val save = canvas.save()
            val path = android.graphics.Path().apply { addCircle(cx, cy, 30f, android.graphics.Path.Direction.CW) }
            canvas.clipPath(path)
            val src = android.graphics.Rect(0, 0, photo.width, photo.height)
            val dst = android.graphics.RectF(cx - 30f, cy - 30f, cx + 30f, cy + 30f)
            canvas.drawBitmap(photo, src, dst, circle)
            canvas.restoreToCount(save)
        } else {
            circle.color = 0xFFFFC857.toInt()
            canvas.drawCircle(cx, cy, 30f, circle)
            circle.color = 0xFF101827.toInt()
            circle.textSize = 22f
            circle.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText("AS", cx, cy + 8f, circle.apply { textAlign = Paint.Align.CENTER })
        }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; textSize = 17f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
        canvas.drawText("ASIF AI VIDEO", left + 82f, top + 36f, label)
        label.textSize = 12f
        label.color = 0xFFFFC857.toInt()
        canvas.drawText("MASTER BD", left + 82f, top + 57f, label)
    }

    private fun drawCharacter(canvas: Canvas, x: Float, y: Float, shirt: Int, frame: Int, wave: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val blink = frame % 83 in 0..4
        // Head and hair
        p.color = 0xFFFFD7B5.toInt()
        canvas.drawCircle(x, y, 66f, p)
        p.color = 0xFF30251F.toInt()
        canvas.drawArc(x - 67f, y - 68f, x + 67f, y + 28f, 180f, 180f, true, p)
        // Eyes blink periodically
        p.color = AndroidColor.BLACK
        if (blink) {
            p.strokeWidth = 5f
            p.style = Paint.Style.STROKE
            canvas.drawLine(x - 31f, y - 10f, x - 14f, y - 10f, p)
            canvas.drawLine(x + 14f, y - 10f, x + 31f, y - 10f, p)
            p.style = Paint.Style.FILL
        } else {
            canvas.drawCircle(x - 22f, y - 10f, 7f, p)
            canvas.drawCircle(x + 22f, y - 10f, 7f, p)
        }
        // Talking mouth changes shape on alternate frames
        p.color = 0xFF8D3434.toInt()
        if (frame % 12 < 6) canvas.drawOval(x - 10f, y + 17f, x + 10f, y + 37f, p)
        else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            canvas.drawArc(x - 22f, y + 8f, x + 22f, y + 42f, 10f, 160f, false, p)
            p.style = Paint.Style.FILL
        }
        // Shirt and neck
        p.color = 0xFFFFD7B5.toInt()
        canvas.drawRect(x - 15f, y + 55f, x + 15f, y + 95f, p)
        p.color = shirt
        canvas.drawRoundRect(x - 62f, y + 78f, x + 62f, y + 225f, 28f, 28f, p)
        // Arms, one waves during selected scenes
        p.color = 0xFFFFD7B5.toInt()
        p.strokeWidth = 18f
        p.strokeCap = Paint.Cap.ROUND
        if (wave) {
            val swing = kotlin.math.sin(frame * 0.22).toFloat() * 18f
            canvas.drawLine(x - 48f, y + 105f, x - 100f, y + 48f + swing, p)
            canvas.drawLine(x + 48f, y + 105f, x + 100f, y + 180f, p)
        } else {
            canvas.drawLine(x - 48f, y + 105f, x - 92f, y + 178f, p)
            canvas.drawLine(x + 48f, y + 105f, x + 92f, y + 178f, p)
        }
        // Legs and shoes
        p.color = 0xFF26364A.toInt()
        canvas.drawRoundRect(x - 43f, y + 210f, x - 8f, y + 285f, 12f, 12f, p)
        canvas.drawRoundRect(x + 8f, y + 210f, x + 43f, y + 285f, 12f, 12f, p)
        p.color = 0xFF202020.toInt()
        canvas.drawRoundRect(x - 55f, y + 270f, x - 3f, y + 292f, 10f, 10f, p)
        canvas.drawRoundRect(x + 3f, y + 270f, x + 55f, y + 292f, 10f, 10f, p)
    }

    private fun drawWrapped(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint, maxWidth: Float, lineHeight: Float) {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) > maxWidth && current.isNotEmpty()) {
                lines.add(current)
                current = word
            } else current = candidate
        }
        if (current.isNotEmpty()) lines.add(current)
        lines.take(4).forEachIndexed { i, value -> canvas.drawText(value, x, y + i * lineHeight, paint) }
    }

    private fun drain(codec: MediaCodec, muxer: MediaMuxer, end: Boolean, onFormat: (Int) -> Unit) {
        val info = MediaCodec.BufferInfo()
        var finished = false
        while (!finished) {
            val outputIndex = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!end) return
                    Thread.sleep(5)
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onFormat(muxer.addTrack(codec.outputFormat))
                outputIndex >= 0 -> {
                    val buffer: ByteBuffer? = codec.getOutputBuffer(outputIndex)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(0, buffer, info)
                    }
                    finished = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(outputIndex, false)
                }
            }
        }
    }
}
