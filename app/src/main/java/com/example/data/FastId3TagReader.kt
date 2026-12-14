package com.example.data

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset

data class FastTagMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: Int = 0,
    val trackNumber: Int = 0,
    val durationMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val isExactDuration: Boolean = false,
    val albumArtBytes: ByteArray? = null
)

/**
 * Pure-Kotlin streaming ID3v2 (v2.2 / v2.3 / v2.4) + MPEG Layer III frame & Xing/Info/VBRI reader.
 * Reads core text tags, embedded APIC/PIC album artwork, and first audio frames in a single stream pass.
 */
object FastId3TagReader {

    private val MPEG1_L3_BITRATES = intArrayOf(
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0
    )
    private val MPEG2_L3_BITRATES = intArrayOf(
        0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0
    )
    private val MPEG1_SAMPLE_RATES = intArrayOf(44100, 48000, 32000)
    private val MPEG2_SAMPLE_RATES = intArrayOf(22050, 24000, 16000)
    private val MPEG25_SAMPLE_RATES = intArrayOf(11025, 12000, 8000)

    private const val MAX_TEXT_FRAME_BYTES = 4096
    private const val MAX_APIC_FRAME_BYTES = 4 * 1024 * 1024 // 4 MB max single cover frame
    private const val MAX_TAG_BYTES_TO_SCAN = 8 * 1024 * 1024 // 8 MB tag scan cap
    private const val MPEG_PROBE_BYTES = 16 * 1024
    private val YEAR_REGEX = Regex("(19|20)\\d{2}")
    private val TRACK_NUM_REGEX = Regex("^(\\d{1,3})")

    fun read(
        rawStream: InputStream,
        fileSizeBytes: Long,
        extractArtwork: Boolean = true
    ): FastTagMetadata {
        val input = BufferedInputStream(rawStream, 16 * 1024)
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var year = 0
        var trackNumber = 0
        var id3TlenMs = 0L
        var audioStartOffset = 0L
        var albumArtBytes: ByteArray? = null
        var hasFrontCover = false

        val header = ByteArray(10)
        input.mark(16)
        val headerRead = readFully(input, header, 10)
        if (headerRead < 10) {
            return FastTagMetadata()
        }

        val hasId3v2 = header[0] == 'I'.code.toByte() &&
            header[1] == 'D'.code.toByte() &&
            header[2] == '3'.code.toByte()

        if (hasId3v2) {
            val majorVersion = header[3].toInt() and 0xFF
            val tagFlags = header[5].toInt() and 0xFF
            val tagUnsync = (tagFlags and 0x80) != 0
            val tagSize = decodeSynchsafe(header, 6)
            val footerSize = if (majorVersion == 4 && (tagFlags and 0x10) != 0) 10 else 0
            audioStartOffset = 10L + tagSize + footerSize

            if (tagSize in 1..MAX_TAG_BYTES_TO_SCAN && majorVersion in 2..4) {
                var remaining = tagSize

                // Skip ID3v2.3/2.4 extended header if present
                if ((tagFlags and 0x40) != 0 && remaining >= 4) {
                    val extBuf = ByteArray(4)
                    if (readFully(input, extBuf, 4) == 4) {
                        remaining -= 4
                        val extSize = if (majorVersion == 4) {
                            decodeSynchsafe(extBuf, 0) - 4
                        } else {
                            decodeBigEndianInt(extBuf, 0)
                        }
                        if (extSize in 1..remaining) {
                            skipExact(input, extSize.toLong())
                            remaining -= extSize
                        }
                    }
                }

                val frameHeaderSize = if (majorVersion == 2) 6 else 10
                val frameHeader = ByteArray(frameHeaderSize)

                while (remaining >= frameHeaderSize) {
                    val r = readFully(input, frameHeader, frameHeaderSize)
                    if (r < frameHeaderSize) break
                    remaining -= frameHeaderSize

                    if (frameHeader[0].toInt() == 0 && frameHeader[1].toInt() == 0) {
                        break
                    }

                    val frameId: String
                    val frameSize: Int
                    var frameFlagsLow = 0
                    if (majorVersion == 2) {
                        frameId = String(frameHeader, 0, 3, Charsets.ISO_8859_1)
                        frameSize = ((frameHeader[3].toInt() and 0xFF) shl 16) or
                            ((frameHeader[4].toInt() and 0xFF) shl 8) or
                            (frameHeader[5].toInt() and 0xFF)
                    } else {
                        frameId = String(frameHeader, 0, 4, Charsets.ISO_8859_1)
                        frameFlagsLow = frameHeader[9].toInt() and 0xFF
                        frameSize = if (majorVersion == 4) {
                            val hasHighBit = (frameHeader[4].toInt() and 0x80) != 0 ||
                                (frameHeader[5].toInt() and 0x80) != 0 ||
                                (frameHeader[6].toInt() and 0x80) != 0 ||
                                (frameHeader[7].toInt() and 0x80) != 0
                            if (hasHighBit) {
                                decodeBigEndianInt(frameHeader, 4)
                            } else {
                                val synch = decodeSynchsafe(frameHeader, 4)
                                if (synch <= remaining) synch else decodeBigEndianInt(frameHeader, 4)
                            }
                        } else {
                            decodeBigEndianInt(frameHeader, 4)
                        }
                    }

                    if (frameSize <= 0 || frameSize > remaining) {
                        break
                    }

                    val isWantedTextFrame = frameId == "TIT2" || frameId == "TT2" ||
                        frameId == "TPE1" || frameId == "TP1" ||
                        frameId == "TALB" || frameId == "TAL" ||
                        frameId == "TDRC" || frameId == "TYER" || frameId == "TYE" || frameId == "TDRL" ||
                        frameId == "TRCK" || frameId == "TRK" ||
                        frameId == "TLEN" || frameId == "TLE"

                    val isArtworkFrame = extractArtwork && !hasFrontCover &&
                        (frameId == "APIC" || frameId == "PIC") &&
                        frameSize <= MAX_APIC_FRAME_BYTES

                    if (isWantedTextFrame && frameSize <= MAX_TEXT_FRAME_BYTES) {
                        val payload = ByteArray(frameSize)
                        if (readFully(input, payload, frameSize) < frameSize) break
                        remaining -= frameSize

                        val text = decodeTextFrame(payload)
                        if (text.isNotBlank()) {
                            when (frameId) {
                                "TIT2", "TT2" -> if (title == null) title = text
                                "TPE1", "TP1" -> if (artist == null) artist = text
                                "TALB", "TAL" -> if (album == null) album = text
                                "TDRC", "TYER", "TYE", "TDRL" -> {
                                    if (year == 0) {
                                        val parsedYear = YEAR_REGEX.find(text)?.value?.toIntOrNull()
                                        if (parsedYear != null && parsedYear in 1900..2100) {
                                            year = parsedYear
                                        }
                                    }
                                }
                                "TRCK", "TRK" -> {
                                    if (trackNumber == 0) {
                                        val parsedNum = TRACK_NUM_REGEX.find(text.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
                                        if (parsedNum != null && parsedNum > 0) {
                                            trackNumber = parsedNum
                                        }
                                    }
                                }
                                "TLEN", "TLE" -> {
                                    val ms = text.toLongOrNull()
                                    if (ms != null && ms > 0L) id3TlenMs = ms
                                }
                            }
                        }
                    } else if (isArtworkFrame) {
                        val rawPayload = ByteArray(frameSize)
                        if (readFully(input, rawPayload, frameSize) < frameSize) break
                        remaining -= frameSize

                        val frameUnsync = tagUnsync || (majorVersion == 4 && (frameFlagsLow and 0x02) != 0)
                        val hasDataLengthIndicator = majorVersion == 4 && (frameFlagsLow and 0x01) != 0
                        val extracted = parsePictureFrame(
                            rawPayload = rawPayload,
                            isId3v22Pic = frameId == "PIC",
                            isUnsync = frameUnsync,
                            hasDataLengthIndicator = hasDataLengthIndicator
                        )
                        if (extracted != null) {
                            if (extracted.isFrontCover || albumArtBytes == null) {
                                albumArtBytes = extracted.imageBytes
                                if (extracted.isFrontCover) {
                                    hasFrontCover = true
                                }
                            }
                        }
                    } else {
                        skipExact(input, frameSize.toLong())
                        remaining -= frameSize
                    }

                    val artSatisfied = !extractArtwork || hasFrontCover
                    if (title != null && artist != null && album != null &&
                        year > 0 && trackNumber > 0 && id3TlenMs > 0L && artSatisfied
                    ) {
                        break
                    }
                }

                // Skip any remaining ID3 padding + optional footer to reach the first MPEG audio frame
                val bytesToSkip = remaining.toLong() + footerSize.toLong()
                if (bytesToSkip > 0L) {
                    skipExact(input, bytesToSkip)
                }
            } else if (tagSize > MAX_TAG_BYTES_TO_SCAN) {
                skipExact(input, tagSize.toLong() + footerSize.toLong())
            }
        } else {
            input.reset()
        }

        val mpegInfo = probeMpegAudioInfo(
            input = input,
            fileSizeBytes = fileSizeBytes,
            audioStartOffset = audioStartOffset
        )

        val finalDurationMs = when {
            mpegInfo.durationMs > 0L && mpegInfo.isExactDuration -> mpegInfo.durationMs
            id3TlenMs > 0L -> id3TlenMs
            mpegInfo.durationMs > 0L -> mpegInfo.durationMs
            else -> 0L
        }
        val finalIsExact = mpegInfo.isExactDuration || id3TlenMs > 0L

        return FastTagMetadata(
            title = title,
            artist = artist,
            album = album,
            year = year,
            trackNumber = trackNumber,
            durationMs = finalDurationMs,
            bitrateKbps = mpegInfo.bitrateKbps,
            isExactDuration = finalIsExact,
            albumArtBytes = albumArtBytes
        )
    }

    private data class ExtractedPicture(
        val imageBytes: ByteArray,
        val isFrontCover: Boolean
    )

    private fun parsePictureFrame(
        rawPayload: ByteArray,
        isId3v22Pic: Boolean,
        isUnsync: Boolean,
        hasDataLengthIndicator: Boolean
    ): ExtractedPicture? {
        if (rawPayload.size < 16) return null
        val startIdx = if (hasDataLengthIndicator && rawPayload.size > 4) 4 else 0
        val payload = if (isUnsync) {
            removeUnsynchronization(rawPayload, startIdx)
        } else if (startIdx > 0) {
            rawPayload.copyOfRange(startIdx, rawPayload.size)
        } else {
            rawPayload
        }

        if (payload.size < 12) return null
        var pos = 0
        val textEncoding = payload[pos++].toInt() and 0xFF

        if (isId3v22Pic) {
            pos += 3 // 3-char image format (e.g. "JPG", "PNG")
        } else {
            // Skip null-terminated MIME type string
            while (pos < payload.size && payload[pos].toInt() != 0) {
                pos++
            }
            if (pos >= payload.size) return null
            pos++ // skip null terminator
        }

        if (pos >= payload.size) return null
        val pictureType = payload[pos++].toInt() and 0xFF

        // Skip null-terminated description according to encoding
        if (textEncoding == 1 || textEncoding == 2) {
            while (pos + 1 < payload.size) {
                if (payload[pos].toInt() == 0 && payload[pos + 1].toInt() == 0) {
                    pos += 2
                    break
                }
                pos += 2
            }
        } else {
            while (pos < payload.size && payload[pos].toInt() != 0) {
                pos++
            }
            if (pos < payload.size) pos++
        }

        if (pos >= payload.size) return null

        // Verify or locate image magic bytes within a small window to tolerate quirky tagger padding
        val imageStart = findImageMagicOffset(payload, pos, minOf(payload.size, pos + 64)) ?: pos
        val imageLength = payload.size - imageStart
        if (imageLength < 32) return null

        val bytes = payload.copyOfRange(imageStart, payload.size)
        if (!hasValidImageSignature(bytes)) return null

        return ExtractedPicture(
            imageBytes = bytes,
            isFrontCover = pictureType == 3
        )
    }

    private fun removeUnsynchronization(data: ByteArray, startOffset: Int): ByteArray {
        val out = ByteArrayOutputStream(data.size - startOffset)
        var i = startOffset
        while (i < data.size) {
            val b = data[i]
            out.write(b.toInt() and 0xFF)
            if ((b.toInt() and 0xFF) == 0xFF && i + 1 < data.size && data[i + 1].toInt() == 0) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }

    private fun findImageMagicOffset(buf: ByteArray, start: Int, limit: Int): Int? {
        for (i in start until (limit - 3)) {
            val b0 = buf[i].toInt() and 0xFF
            val b1 = buf[i + 1].toInt() and 0xFF
            val b2 = buf[i + 2].toInt() and 0xFF
            val b3 = buf[i + 3].toInt() and 0xFF
            // JPEG: FF D8 FF
            if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return i
            // PNG: 89 50 4E 47
            if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return i
            // WEBP: RIFF
            if (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46) return i
            // GIF: GIF8
            if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return i
        }
        return null
    }

    private fun hasValidImageSignature(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        return (b0 == 0xFF && b1 == 0xD8) || // JPEG
            (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) || // PNG
            (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46) || // WebP
            (b0 == 0x47 && b1 == 0x49 && b2 == 0x46) // GIF
    }

    private data class MpegFrameHeader(
        val offset: Int,
        val versionBits: Int,
        val bitrateKbps: Int,
        val sampleRate: Int,
        val sampleRateIndex: Int,
        val padding: Int,
        val channelMode: Int,
        val samplesPerFrame: Int,
        val frameLength: Int
    )

    private data class MpegProbeResult(
        val durationMs: Long = 0L,
        val bitrateKbps: Int = 0,
        val isExactDuration: Boolean = false
    )

    private fun parseMpegL3Header(buf: ByteArray, offset: Int, length: Int): MpegFrameHeader? {
        if (offset < 0 || offset + 4 > length) return null
        val b0 = buf[offset].toInt() and 0xFF
        val b1 = buf[offset + 1].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null

        val versionBits = (b1 shr 3) and 0x03
        val layerBits = (b1 shr 1) and 0x03
        if (versionBits == 1 || layerBits != 1) return null

        val b2 = buf[offset + 2].toInt() and 0xFF
        val bitrateIndex = (b2 shr 4) and 0x0F
        val sampleRateIndex = (b2 shr 2) and 0x03
        val padding = (b2 shr 1) and 0x01
        if (bitrateIndex == 0 || bitrateIndex == 15 || sampleRateIndex == 3) return null

        val b3 = buf[offset + 3].toInt() and 0xFF
        val channelMode = (b3 shr 6) and 0x03

        val bitrateKbps = if (versionBits == 3) {
            MPEG1_L3_BITRATES[bitrateIndex]
        } else {
            MPEG2_L3_BITRATES[bitrateIndex]
        }
        val sampleRate = when (versionBits) {
            3 -> MPEG1_SAMPLE_RATES[sampleRateIndex]
            2 -> MPEG2_SAMPLE_RATES[sampleRateIndex]
            0 -> MPEG25_SAMPLE_RATES[sampleRateIndex]
            else -> return null
        }
        if (bitrateKbps <= 0 || sampleRate <= 0) return null

        val samplesPerFrame = if (versionBits == 3) 1152 else 576
        val frameLength = ((samplesPerFrame / 8) * bitrateKbps * 1000) / sampleRate + padding
        if (frameLength < 24 || frameLength > 4096) return null

        return MpegFrameHeader(
            offset = offset,
            versionBits = versionBits,
            bitrateKbps = bitrateKbps,
            sampleRate = sampleRate,
            sampleRateIndex = sampleRateIndex,
            padding = padding,
            channelMode = channelMode,
            samplesPerFrame = samplesPerFrame,
            frameLength = frameLength
        )
    }

    private fun probeMpegAudioInfo(
        input: InputStream,
        fileSizeBytes: Long,
        audioStartOffset: Long
    ): MpegProbeResult {
        val probe = ByteArray(MPEG_PROBE_BYTES)
        val n = readFully(input, probe, probe.size)
        if (n < 4) return MpegProbeResult()

        for (i in 0 until (n - 3)) {
            val first = parseMpegL3Header(probe, i, n) ?: continue

            val vbrResult = parseXingOrVbriHeader(probe, n, first)
            if (vbrResult != null) {
                return vbrResult
            }

            val nextOffset = i + first.frameLength
            if (nextOffset + 4 > n) continue
            val second = parseMpegL3Header(probe, nextOffset, n) ?: continue
            if (second.versionBits != first.versionBits || second.sampleRateIndex != first.sampleRateIndex) {
                continue
            }

            val bitrates = ArrayList<Int>(16)
            bitrates.add(first.bitrateKbps)
            bitrates.add(second.bitrateKbps)
            var cursor = nextOffset + second.frameLength
            var steps = 0
            while (steps < 14 && cursor + 4 <= n) {
                val frame = parseMpegL3Header(probe, cursor, n) ?: break
                if (frame.versionBits != first.versionBits || frame.sampleRateIndex != first.sampleRateIndex) {
                    break
                }
                bitrates.add(frame.bitrateKbps)
                cursor += frame.frameLength
                steps++
            }

            val isConstantBitrate = bitrates.size >= 3 && bitrates.all { it == first.bitrateKbps }
            val effectiveAudioBytes = (fileSizeBytes - (audioStartOffset + i)).coerceAtLeast(0L)

            if (isConstantBitrate && effectiveAudioBytes > 0L) {
                val durationMs = (effectiveAudioBytes * 8L) / first.bitrateKbps
                return MpegProbeResult(
                    durationMs = durationMs,
                    bitrateKbps = first.bitrateKbps,
                    isExactDuration = true
                )
            }

            val nonMinimal = bitrates.filter { it > 32 }
            val avgBitrate = (if (nonMinimal.isNotEmpty()) nonMinimal else bitrates).average().toInt()
            val estimatedDurationMs = if (avgBitrate > 0 && effectiveAudioBytes > 0L) {
                (effectiveAudioBytes * 8L) / avgBitrate
            } else {
                0L
            }
            return MpegProbeResult(
                durationMs = estimatedDurationMs,
                bitrateKbps = avgBitrate,
                isExactDuration = false
            )
        }

        return MpegProbeResult()
    }

    private fun parseXingOrVbriHeader(
        buf: ByteArray,
        length: Int,
        frame: MpegFrameHeader
    ): MpegProbeResult? {
        val frameEnd = minOf(frame.offset + frame.frameLength, length)

        val sideInfoSize = when {
            frame.versionBits == 3 && frame.channelMode == 3 -> 17
            frame.versionBits == 3 -> 32
            frame.channelMode == 3 -> 9
            else -> 17
        }
        val expectedXingOffset = frame.offset + 4 + sideInfoSize

        val xingOffset = when {
            matchesFourCc(buf, expectedXingOffset, frameEnd, 'X', 'i', 'n', 'g') ||
                matchesFourCc(buf, expectedXingOffset, frameEnd, 'I', 'n', 'f', 'o') -> expectedXingOffset
            else -> findFourCcInRange(buf, frame.offset + 4, frameEnd, 'X', 'i', 'n', 'g')
                ?: findFourCcInRange(buf, frame.offset + 4, frameEnd, 'I', 'n', 'f', 'o')
        }

        if (xingOffset != null && xingOffset + 8 <= frameEnd) {
            val flags = decodeBigEndianInt(buf, xingOffset + 4)
            val hasFrames = (flags and 0x01) != 0
            val hasBytes = (flags and 0x02) != 0
            var pos = xingOffset + 8

            if (hasFrames && pos + 4 <= frameEnd) {
                val totalFrames = decodeBigEndianInt(buf, pos).toLong() and 0xFFFFFFFFL
                pos += 4
                val totalBytes = if (hasBytes && pos + 4 <= frameEnd) {
                    decodeBigEndianInt(buf, pos).toLong() and 0xFFFFFFFFL
                } else {
                    0L
                }
                if (totalFrames > 0L) {
                    val durationMs = (totalFrames * frame.samplesPerFrame.toLong() * 1000L) / frame.sampleRate.toLong()
                    val avgBitrate = if (totalBytes > 0L && durationMs > 0L) {
                        ((totalBytes * 8L) / durationMs).toInt()
                    } else {
                        frame.bitrateKbps
                    }
                    if (durationMs > 0L) {
                        return MpegProbeResult(
                            durationMs = durationMs,
                            bitrateKbps = avgBitrate,
                            isExactDuration = true
                        )
                    }
                }
            }
        }

        val vbriOffset = frame.offset + 36
        if (matchesFourCc(buf, vbriOffset, frameEnd, 'V', 'B', 'R', 'I') && vbriOffset + 18 <= frameEnd) {
            val totalBytes = decodeBigEndianInt(buf, vbriOffset + 10).toLong() and 0xFFFFFFFFL
            val totalFrames = decodeBigEndianInt(buf, vbriOffset + 14).toLong() and 0xFFFFFFFFL
            if (totalFrames > 0L) {
                val durationMs = (totalFrames * frame.samplesPerFrame.toLong() * 1000L) / frame.sampleRate.toLong()
                val avgBitrate = if (totalBytes > 0L && durationMs > 0L) {
                    ((totalBytes * 8L) / durationMs).toInt()
                } else {
                    frame.bitrateKbps
                }
                if (durationMs > 0L) {
                    return MpegProbeResult(
                        durationMs = durationMs,
                        bitrateKbps = avgBitrate,
                        isExactDuration = true
                    )
                }
            }
        }

        return null
    }

    private fun matchesFourCc(
        buf: ByteArray,
        offset: Int,
        limit: Int,
        c0: Char,
        c1: Char,
        c2: Char,
        c3: Char
    ): Boolean {
        if (offset < 0 || offset + 4 > limit) return false
        return buf[offset] == c0.code.toByte() &&
            buf[offset + 1] == c1.code.toByte() &&
            buf[offset + 2] == c2.code.toByte() &&
            buf[offset + 3] == c3.code.toByte()
    }

    private fun findFourCcInRange(
        buf: ByteArray,
        start: Int,
        end: Int,
        c0: Char,
        c1: Char,
        c2: Char,
        c3: Char
    ): Int? {
        for (idx in start..(end - 4)) {
            if (matchesFourCc(buf, idx, end, c0, c1, c2, c3)) return idx
        }
        return null
    }

    private fun decodeTextFrame(payload: ByteArray): String {
        if (payload.size <= 1) return ""
        val encoding = payload[0].toInt() and 0xFF
        val raw = when (encoding) {
            0 -> String(payload, 1, payload.size - 1, Charsets.ISO_8859_1)
            1 -> decodeUtf16WithBom(payload, 1, payload.size - 1)
            2 -> String(payload, 1, payload.size - 1, Charset.forName("UTF-16BE"))
            3 -> String(payload, 1, payload.size - 1, Charsets.UTF_8)
            else -> String(payload, 1, payload.size - 1, Charsets.UTF_8)
        }
        return sanitizeText(raw)
    }

    private fun decodeUtf16WithBom(bytes: ByteArray, offset: Int, length: Int): String {
        if (length < 2) return ""
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        return when {
            b0 == 0xFF && b1 == 0xFE -> String(bytes, offset + 2, length - 2, Charset.forName("UTF-16LE"))
            b0 == 0xFE && b1 == 0xFF -> String(bytes, offset + 2, length - 2, Charset.forName("UTF-16BE"))
            else -> String(bytes, offset, length, Charset.forName("UTF-16"))
        }
    }

    private fun sanitizeText(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch == '\u0000') break
            if (ch.code >= 0x20 || ch == '\t') sb.append(ch)
        }
        return sb.toString().trim()
    }

    private fun decodeSynchsafe(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)
    }

    private fun decodeBigEndianInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun readFully(input: InputStream, buffer: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val r = input.read(buffer, total, length - total)
            if (r == -1) break
            total += r
        }
        return total
    }

    private fun skipExact(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val discard = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val r = input.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
                if (r == -1) break
                remaining -= r
            }
        }
    }
}
