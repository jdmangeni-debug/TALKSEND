package com.example.whatsapp

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Pure-Kotlin RFC 3533 + RFC 7845 Ogg/Opus container muxer.
 *
 * Writes strictly valid OggS pages with RFC 3533 CRC-32 checksums, OpusHead (v1, mono, 48kHz-based
 * pre-skip), OpusTags comment header, and exact 48kHz-clocked granule positions derived directly
 * from each RFC 6716 Opus packet's TOC byte.
 */
object OggOpusMuxer {

    private const val OGG_CRC_POLY = 0x04C11DB7
    private const val DEFAULT_OPUS_PRESKIP_48K = 312
    private const val MAX_PACKETS_PER_PAGE = 20
    private const val MAX_SEGMENTS_PER_PAGE = 220

    private val crcTable: IntArray by lazy {
        IntArray(256) { index ->
            var r = index shl 24
            for (bit in 0 until 8) {
                r = if ((r and 0x80000000.toInt()) != 0) {
                    (r shl 1) xor OGG_CRC_POLY
                } else {
                    r shl 1
                }
            }
            r
        }
    }

    /**
     * Computes RFC 3533 Ogg CRC-32 over [pageBytes], treating header checksum bytes [22..25] as 0.
     */
    fun computeOggCrc32(pageBytes: ByteArray): Int {
        var crc = 0
        for (i in pageBytes.indices) {
            val b = if (i in 22..25) 0 else (pageBytes[i].toInt() and 0xFF)
            val tableIdx = ((crc ushr 24) xor b) and 0xFF
            crc = (crc shl 8) xor crcTable[tableIdx]
        }
        return crc
    }

    /**
     * Parses RFC 6716 §3.1 Table-of-Contents (TOC) byte to compute the exact number of
     * 48,000 Hz PCM samples contained in [packet]. Returns 0 if packet is empty/invalid.
     */
    fun parseOpusPacketSamples48k(packet: ByteArray): Int {
        if (packet.isEmpty()) return 0
        val toc = packet[0].toInt() and 0xFF
        val config = (toc ushr 3) and 0x1F
        val code = toc and 0x03

        val frameSize48k = when {
            config < 12 -> {
                // SILK-only: 10, 20, 40, 60 ms
                when (config and 0x03) {
                    0 -> 480
                    1 -> 960
                    2 -> 1920
                    else -> 2880
                }
            }
            config < 16 -> {
                // Hybrid SILK+CELT: 10, 20 ms
                if ((config and 0x01) == 0) 480 else 960
            }
            else -> {
                // CELT-only: 2.5, 5, 10, 20 ms
                when (config and 0x03) {
                    0 -> 120
                    1 -> 240
                    2 -> 480
                    else -> 960
                }
            }
        }

        val frameCount = when (code) {
            0 -> 1
            1, 2 -> 2
            else -> {
                if (packet.size < 2) return 0
                val count = packet[1].toInt() and 0x3F
                if (count == 0) return 0
                count
            }
        }

        val total = frameCount * frameSize48k
        // RFC 6716 §3.2.5 limits single packet duration to <= 120 ms (5760 samples @ 48kHz)
        return if (total in 120..5760) total else 0
    }

    /**
     * Extracts pre-skip (at 48kHz) from MediaCodec Opus CSD buffer (`OpusHead` or `AOPUSHDR`),
     * or returns [DEFAULT_OPUS_PRESKIP_48K] if unavailable.
     */
    fun extractPreSkipFromCsd(csd0: ByteArray?, codecDelayNs: Long = 0L): Int {
        if (csd0 != null && csd0.size >= 19) {
            val headMagic = String(csd0, 0, 8, Charsets.US_ASCII)
            if (headMagic == "OpusHead") {
                val preSkip = ByteBuffer.wrap(csd0, 10, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                if (preSkip in 0..48000) return preSkip
            }
            // Android unified AOPUSHDR format embeds CodecDelay at offset 10 (8 bytes ns) or OpusHead inside
            if (headMagic == "AOPUSHDR" && csd0.size >= 24) {
                val delayNs = ByteBuffer.wrap(csd0, 10, 8).order(ByteOrder.LITTLE_ENDIAN).long
                if (delayNs in 1L..1_000_000_000L) {
                    return ((delayNs * 48_000L) / 1_000_000_000L).toInt().coerceIn(80, 48000)
                }
            }
        }
        if (codecDelayNs in 1L..1_000_000_000L) {
            return ((codecDelayNs * 48_000L) / 1_000_000_000L).toInt().coerceIn(80, 48000)
        }
        return DEFAULT_OPUS_PRESKIP_48K
    }

    fun buildOpusHeadPacket(
        channels: Int = 1,
        preSkip48k: Int = DEFAULT_OPUS_PRESKIP_48K,
        inputSampleRateHz: Int = 16000,
        outputGainQ78: Int = 0
    ): ByteArray {
        return ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusHead".toByteArray(Charsets.US_ASCII))
            put(1.toByte()) // Opus encapsulation version 1
            put(channels.coerceIn(1, 2).toByte())
            putShort(preSkip48k.coerceIn(0, 65535).toShort())
            putInt(inputSampleRateHz.coerceAtLeast(8000))
            putShort(outputGainQ78.toShort())
            put(0.toByte()) // Mapping family 0 (mono / stereo)
        }.array()
    }

    fun buildOpusTagsPacket(vendor: String = "TalkSend"): ByteArray {
        val vendorBytes = vendor.ifBlank { "TalkSend" }.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(16 + vendorBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusTags".toByteArray(Charsets.US_ASCII))
            putInt(vendorBytes.size)
            put(vendorBytes)
            putInt(0) // user comment list length
        }.array()
    }

    /**
     * Writes an RFC 7845 Ogg/Opus file from encoded RFC 6716 Opus [audioPackets].
     */
    fun writeOggOpusFile(
        outputFile: File,
        audioPackets: List<ByteArray>,
        inputSampleRateHz: Int = 16000,
        channels: Int = 1,
        preSkip48k: Int = DEFAULT_OPUS_PRESKIP_48K,
        vendor: String = "TalkSend",
        serialNumber: Int = ((System.nanoTime() xor outputFile.name.hashCode().toLong()).toInt()).let {
            if (it == 0) 0x54414C4B else abs(it)
        }
    ) {
        val validPackets = audioPackets.filter { parseOpusPacketSamples48k(it) > 0 }
        require(validPackets.isNotEmpty()) {
            "Cannot write OGG/Opus file without valid encoded Opus audio packets."
        }

        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).use { fos ->
            var pageSeq = 0

            // Page 0: OpusHead (BOS, granulepos = 0)
            val opusHead = buildOpusHeadPacket(
                channels = channels,
                preSkip48k = preSkip48k,
                inputSampleRateHz = inputSampleRateHz
            )
            fos.write(
                buildOggPage(
                    packets = listOf(opusHead),
                    headerType = 0x02,
                    granulePosition = 0L,
                    serialNumber = serialNumber,
                    pageSequence = pageSeq++
                )
            )

            // Page 1: OpusTags (granulepos = 0)
            val opusTags = buildOpusTagsPacket(vendor = vendor)
            fos.write(
                buildOggPage(
                    packets = listOf(opusTags),
                    headerType = 0x00,
                    granulePosition = 0L,
                    serialNumber = serialNumber,
                    pageSequence = pageSeq++
                )
            )

            // Pages 2..N: Audio packets with cumulative 48kHz granule positions
            var totalSamples48k = 0L
            var index = 0
            while (index < validPackets.size) {
                val pagePackets = ArrayList<ByteArray>(MAX_PACKETS_PER_PAGE)
                var pageSegments = 0

                while (index < validPackets.size) {
                    val pkt = validPackets[index]
                    val pktSegments = (pkt.size / 255) + 1
                    if (pagePackets.isNotEmpty() &&
                        (pagePackets.size >= MAX_PACKETS_PER_PAGE || pageSegments + pktSegments > MAX_SEGMENTS_PER_PAGE)
                    ) {
                        break
                    }
                    pagePackets.add(pkt)
                    pageSegments += pktSegments
                    totalSamples48k += parseOpusPacketSamples48k(pkt).toLong()
                    index++
                }

                val isLastPage = index >= validPackets.size
                val headerType = if (isLastPage) 0x04 else 0x00
                fos.write(
                    buildOggPage(
                        packets = pagePackets,
                        headerType = headerType,
                        granulePosition = totalSamples48k,
                        serialNumber = serialNumber,
                        pageSequence = pageSeq++
                    )
                )
            }
            fos.flush()
        }
    }

    internal fun buildOggPage(
        packets: List<ByteArray>,
        headerType: Int,
        granulePosition: Long,
        serialNumber: Int,
        pageSequence: Int
    ): ByteArray {
        val segmentTable = ByteArrayOutputStream()
        var bodySize = 0
        for (pkt in packets) {
            var remaining = pkt.size
            while (remaining >= 255) {
                segmentTable.write(255)
                remaining -= 255
            }
            segmentTable.write(remaining)
            bodySize += pkt.size
        }
        val segBytes = segmentTable.toByteArray()
        require(segBytes.size in 1..255) {
            "Ogg page segment count ${segBytes.size} out of valid 1..255 range."
        }

        val pageSize = 27 + segBytes.size + bodySize
        val page = ByteArray(pageSize)
        val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
        buf.put('O'.code.toByte())
        buf.put('g'.code.toByte())
        buf.put('g'.code.toByte())
        buf.put('S'.code.toByte())
        buf.put(0.toByte()) // stream structure version 0
        buf.put(headerType.toByte())
        buf.putLong(granulePosition)
        buf.putInt(serialNumber)
        buf.putInt(pageSequence)
        buf.putInt(0) // CRC placeholder
        buf.put(segBytes.size.toByte())
        buf.put(segBytes)
        for (pkt in packets) {
            buf.put(pkt)
        }

        val crc = computeOggCrc32(page)
        ByteBuffer.wrap(page, 22, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc)
        return page
    }
}
