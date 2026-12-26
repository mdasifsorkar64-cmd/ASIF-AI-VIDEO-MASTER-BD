package com.asif.videomaster

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Converts Android TTS PCM WAV to AAC and combines it with the rendered MP4. */
object VoiceVideoMuxer {
    fun merge(video: File, wav: File, output: File) {
        val aacMp4 = File(output.parentFile, "asif_voice_track.mp4")
        encodeWavToAacMp4(wav, aacMp4)
        try { muxTracks(video, aacMp4, output) } finally { aacMp4.delete() }
    }

    fun concatenateWavs(inputs: List<File>, output: File) {
        require(inputs.isNotEmpty()) { "কোনো ভয়েস অংশ পাওয়া যায়নি" }
        val parts = inputs.map { it to readWav(it) }
        val first = parts.first().second
        require(parts.all { it.second.sampleRate == first.sampleRate && it.second.channels == first.channels && it.second.bits == 16 }) {
            "সব ভয়েস অংশের অডিও ফরম্যাট এক হতে হবে"
        }
        val dataSize = parts.sumOf { it.second.pcmSize.toLong() }
        require(dataSize <= 0xffffffffL - 36L) { "ভয়েস ফাইলটি খুব বড়" }
        RandomAccessFile(output, "rw").use { out ->
            out.setLength(0)
            fun ascii(value: String) { out.write(value.toByteArray(Charsets.US_ASCII)) }
            fun leInt(value: Long) {
                out.write((value and 255L).toInt())
                out.write(((value shr 8) and 255L).toInt())
                out.write(((value shr 16) and 255L).toInt())
                out.write(((value shr 24) and 255L).toInt())
            }
            fun leShort(value: Int) { out.write(value and 255); out.write((value shr 8) and 255) }
            ascii("RIFF"); leInt(36L + dataSize); ascii("WAVE")
            ascii("fmt "); leInt(16L); leShort(1); leShort(first.channels)
            leInt(first.sampleRate.toLong()); leInt(first.sampleRate.toLong() * first.channels * 2)
            leShort(first.channels * 2); leShort(16); ascii("data"); leInt(dataSize)
            parts.forEach { (file, wav) ->
                RandomAccessFile(file, "r").use { source ->
                    source.seek(wav.pcmOffset)
                    var remaining = wav.pcmSize
                    val buffer = ByteArray(64 * 1024)
                    while (remaining > 0) {
                        val count = minOf(buffer.size, remaining)
                        source.readFully(buffer, 0, count)
                        out.write(buffer, 0, count)
                        remaining -= count
                    }
                }
            }
        }
    }

    private data class Wav(val pcmOffset: Long, val pcmSize: Int, val sampleRate: Int, val channels: Int, val bits: Int)

    private fun readWav(file: File): Wav {
        RandomAccessFile(file, "r").use { raf ->
            require(raf.length() > 44) { "বাংলা ভয়েস ফাইল খালি এসেছে" }
            check(raf.readUTF8(4) == "RIFF") { "WAV ফরম্যাট পাওয়া যায়নি" }
            raf.skipBytes(4)
            check(raf.readUTF8(4) == "WAVE") { "WAV ফরম্যাট সঠিক নয়" }
            var rate = 0
            var channels = 0
            var bits = 0
            var offset = -1L
            var size = 0
            while (raf.filePointer + 8 <= raf.length()) {
                val id = raf.readUTF8(4)
                val chunkSize = Integer.reverseBytes(raf.readInt()).toLong() and 0xffffffffL
                val start = raf.filePointer
                if (id == "fmt ") {
                    val format = java.lang.Short.reverseBytes(raf.readShort()).toInt() and 0xffff
                    channels = java.lang.Short.reverseBytes(raf.readShort()).toInt() and 0xffff
                    rate = Integer.reverseBytes(raf.readInt())
                    raf.skipBytes(6)
                    bits = java.lang.Short.reverseBytes(raf.readShort()).toInt() and 0xffff
                    require(format == 1 && bits == 16) { "ফোনের TTS ১৬-bit PCM দেয়নি" }
                } else if (id == "data") {
                    offset = start
                    size = chunkSize.coerceAtMost((raf.length() - start)).toInt()
                    break
                }
                raf.seek(start + chunkSize + (chunkSize and 1L))
            }
            require(offset >= 0 && rate > 0 && channels in 1..2 && size > 0) { "WAV অডিও ডেটা পড়া যায়নি" }
            return Wav(offset, size, rate, channels, bits)
        }
    }

    private fun RandomAccessFile.readUTF8(n: Int): String {
        val b = ByteArray(n); readFully(b); return String(b, Charsets.US_ASCII)
    }

    private fun encodeWavToAacMp4(wav: File, output: File) {
        val info = readWav(wav)
        val format = MediaFormat.createAudioFormat("audio/mp4a-latm", info.sampleRate, info.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType("audio/mp4a-latm")
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        var audioTrack = -1
        var inputDone = false
        var outputDone = false
        var bytesFed = 0
        val bytesPerFrame = info.channels * 2
        val bufferInfo = MediaCodec.BufferInfo()
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            RandomAccessFile(wav, "r").use { raf ->
                raf.seek(info.pcmOffset)
                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(10000)
                        if (inputIndex >= 0) {
                            val input = codec.getInputBuffer(inputIndex)!!
                            input.clear()
                            val remaining = info.pcmSize - bytesFed
                            if (remaining <= 0) {
                                val pts = (bytesFed.toLong() / bytesPerFrame * 1_000_000L) / info.sampleRate
                                codec.queueInputBuffer(inputIndex, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val count = minOf(input.remaining(), remaining)
                                val aligned = count - count % bytesPerFrame
                                val data = ByteArray(aligned)
                                raf.readFully(data)
                                input.put(data)
                                val pts = (bytesFed.toLong() / bytesPerFrame * 1_000_000L) / info.sampleRate
                                codec.queueInputBuffer(inputIndex, 0, aligned, pts, 0)
                                bytesFed += aligned
                            }
                        }
                    }
                    val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10000)
                    when {
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            audioTrack = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            started = true
                        }
                        outIndex >= 0 -> {
                            val out = codec.getOutputBuffer(outIndex)
                            if (out != null && bufferInfo.size > 0 && started && bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                out.position(bufferInfo.offset); out.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(audioTrack, out, bufferInfo)
                            }
                            outputDone = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(outIndex, false)
                        }
                    }
                }
            }
            check(started) { "বাংলা ভয়েস AAC-তে রূপান্তর করা যায়নি" }
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            if (started) try { muxer.stop() } catch (_: Exception) {}
            muxer.release()
        }
    }

    private fun muxTracks(video: File, audio: File, output: File) {
        val v = MediaExtractor()
        val a = MediaExtractor()
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            v.setDataSource(video.absolutePath)
            a.setDataSource(audio.absolutePath)
            var vt = -1
            var at = -1
            for (i in 0 until v.trackCount) if (v.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) { vt = i; break }
            for (i in 0 until a.trackCount) if (a.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { at = i; break }
            require(vt >= 0 && at >= 0) { "ভিডিও বা ভয়েস ট্র্যাক পাওয়া যায়নি" }
            val outV = muxer.addTrack(v.getTrackFormat(vt))
            val outA = muxer.addTrack(a.getTrackFormat(at))
            muxer.start()
            v.selectTrack(vt); a.selectTrack(at)
            copySamples(v, muxer, outV)
            copySamples(a, muxer, outA)
        } finally {
            try { muxer.stop() } catch (_: Exception) {}
            muxer.release(); v.release(); a.release()
        }
    }

    private fun copySamples(extractor: MediaExtractor, muxer: MediaMuxer, track: Int, timestampOffsetUs: Long = 0L) {
        val buffer = ByteBuffer.allocate(1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.set(0, size, extractor.sampleTime + timestampOffsetUs, extractor.sampleFlags)
            muxer.writeSampleData(track, buffer, info)
            extractor.advance()
        }
    }
}
