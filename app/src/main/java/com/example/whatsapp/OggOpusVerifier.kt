package com.example.whatsapp

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class OggOpusCheckStatus {
    PASS,
    WARN,
    FAIL
}

data class OggOpusCheckItem(
    val id: String,
    val label: String,
    val status: OggOpusCheckStatus,
    val detail: String
)

data class OggOpusStructureReport(
    val fileName: String,
    val fileSizeBytes: Long,
    val extensionValid: Boolean,
    val oggPageCount: Int,
    val hasBosFlag: Boolean,
    val hasEosFlag: Boolean,
    val hasOpusHead: Boolean,
    val opusVersion: Int,
    val channelCount: Int,
    val preSkip: Int,
    val inputSampleRateHz: Int,
    val mappingFamily: Int,
    val hasOpusTags: Boolean,
    val vendorString: String,
    val audioDataPageCount: Int,
    val audioDataPacketCount: Int,
    val allCrcValid: Boolean = false,
    val granulePositionsValid: Boolean = false,
    val finalGranulePos: Long = 0L,
    val estimatedDurationMs: Long = 0L,
    val checks: List<OggOpusCheckItem>,
    val isValidOggContainer: Boolean,
    val meetsWhatsAppVoiceNoteSpec: Boolean,
    val summary: String
)

/**
 * Verifies that an encoded audio file conforms to the Ogg/Opus container and bitstream
 * structure expected by WhatsApp and WhatsApp Business voice notes:
 * - Valid OggS page capture headers starting at byte 0
 * - Valid RFC 3533 Ogg page CRC-32 checksums on every page
 * - BOS flag on page 0 and EOS flag on the final page
 * - Monotonic 48kHz granule positions (> preSkip on final audio page)
 * - OpusHead identification packet (version 1, mono 1 channel, 16 kHz preferred input rate, mapping family 0)
 * - OpusTags comment packet
 * - One or more valid RFC 6716 encoded Opus audio packets
 */
object OggOpusVerifier {

    private val OGG_MAGIC = byteArrayOf('O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte())
    private val OPUS_HEAD_MAGIC = "OpusHead".toByteArray(Charsets.US_ASCII)
    private val OPUS_TAGS_MAGIC = "OpusTags".toByteArray(Charsets.US_ASCII)

    fun verifyFile(file: File, expectedMimeType: String = "audio/ogg"): OggOpusStructureReport {
        if (!file.exists() || !file.isFile) {
            return emptyErrorReport(
                fileName = file.name,
                fileSizeBytes = 0L,
                reason = "File does not exist on disk."
            )
        }
        val bytes = try {
            file.readBytes()
        } catch (e: Exception) {
            return emptyErrorReport(
                fileName = file.name,
                fileSizeBytes = file.length(),
                reason = "Unable to read file: ${e.localizedMessage ?: "I/O error"}"
            )
        }
        return verifyBytes(
            fileName = file.name,
            bytes = bytes,
            expectedMimeType = expectedMimeType
        )
    }

    fun verifyBytes(
        fileName: String,
        bytes: ByteArray,
        expectedMimeType: String = "audio/ogg"
    ): OggOpusStructureReport {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val extensionValid = ext == "ogg" || ext == "opus"

        if (bytes.size < 27) {
            return emptyErrorReport(
                fileName = fileName,
                fileSizeBytes = bytes.size.toLong(),
                reason = "File is too small (${bytes.size} bytes) to contain a valid Ogg page."
            )
        }

        val checks = mutableListOf<OggOpusCheckItem>()
        checks += OggOpusCheckItem(
            id = "file_extension",
            label = "Voice-Note Extension",
            status = if (extensionValid) OggOpusCheckStatus.PASS else OggOpusCheckStatus.FAIL,
            detail = if (extensionValid) {
                "Extension .$ext matches WhatsApp voice-note expectation (.ogg / .opus)."
            } else {
                "Extension .$ext is not .ogg or .opus (MIME=$expectedMimeType)."
            }
        )

        var offset = 0
        var pageCount = 0
        var firstPageBos = false
        var lastPageEos = false
        var expectedSeq = 0
        var sequenceContiguous = true
        var parseError: String? = null
        var crcFailures = 0
        var firstCrcFailurePage = -1
        val pageGranules = mutableListOf<Long>()

        val completedPackets = mutableListOf<ByteArray>()
        var currentPacketBuffer = ByteArrayOutputStream()

        while (offset + 27 <= bytes.size) {
            if (!matchesAt(bytes, offset, OGG_MAGIC)) {
                parseError = "Missing 'OggS' capture pattern at byte offset $offset."
                break
            }

            val streamVersion = bytes[offset + 4].toInt() and 0xFF
            if (streamVersion != 0) {
                parseError = "Unsupported Ogg stream version $streamVersion at page $pageCount."
                break
            }

            val headerType = bytes[offset + 5].toInt() and 0xFF
            val isBos = (headerType and 0x02) != 0
            val isEos = (headerType and 0x04) != 0
            if (pageCount == 0) {
                firstPageBos = isBos
            }
            lastPageEos = isEos

            val granulePos = ByteBuffer.wrap(bytes, offset + 6, 8).order(ByteOrder.LITTLE_ENDIAN).long
            val storedCrc = ByteBuffer.wrap(bytes, offset + 22, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val pageSeq = ByteBuffer.wrap(bytes, offset + 18, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (pageSeq != expectedSeq) {
                sequenceContiguous = false
            }
            expectedSeq = pageSeq + 1

            val segmentCount = bytes[offset + 26].toInt() and 0xFF
            val tableStart = offset + 27
            val bodyStart = tableStart + segmentCount
            if (bodyStart > bytes.size) {
                parseError = "Truncated Ogg segment table at page $pageCount."
                break
            }

            var bodyLength = 0
            for (s in 0 until segmentCount) {
                bodyLength += bytes[tableStart + s].toInt() and 0xFF
            }
            if (bodyStart + bodyLength > bytes.size) {
                parseError = "Truncated Ogg page body at page $pageCount (expected $bodyLength bytes)."
                break
            }

            val pageTotalLen = (bodyStart + bodyLength) - offset
            val pageSlice = bytes.copyOfRange(offset, offset + pageTotalLen)
            val computedCrc = OggOpusMuxer.computeOggCrc32(pageSlice)
            if (computedCrc != storedCrc) {
                crcFailures++
                if (firstCrcFailurePage == -1) firstCrcFailurePage = pageCount
            }
            pageGranules += granulePos

            var segBodyOffset = bodyStart
            for (s in 0 until segmentCount) {
                val lacing = bytes[tableStart + s].toInt() and 0xFF
                if (lacing > 0) {
                    currentPacketBuffer.write(bytes, segBodyOffset, lacing)
                    segBodyOffset += lacing
                }
                if (lacing < 255) {
                    completedPackets += currentPacketBuffer.toByteArray()
                    currentPacketBuffer = ByteArrayOutputStream()
                }
            }

            pageCount++
            offset = bodyStart + bodyLength
            if (isEos) break
        }

        if (currentPacketBuffer.size() > 0) {
            completedPackets += currentPacketBuffer.toByteArray()
        }

        val isValidOggContainer = parseError == null && pageCount >= 1
        checks += OggOpusCheckItem(
            id = "ogg_pages",
            label = "OggS Framing & Pages",
            status = when {
                parseError != null -> OggOpusCheckStatus.FAIL
                pageCount >= 3 -> OggOpusCheckStatus.PASS
                else -> OggOpusCheckStatus.WARN
            },
            detail = parseError ?: "Parsed $pageCount OggS page(s), contiguous sequence=${if (sequenceContiguous) "yes" else "warning"}."
        )

        val allCrcValid = isValidOggContainer && crcFailures == 0
        checks += OggOpusCheckItem(
            id = "ogg_crc32",
            label = "Ogg Page CRC-32 Checksums",
            status = if (allCrcValid) OggOpusCheckStatus.PASS else OggOpusCheckStatus.FAIL,
            detail = if (allCrcValid) {
                "All $pageCount OggS page CRC-32 checksums verified."
            } else if (!isValidOggContainer) {
                "Cannot verify CRC-32 due to container parse failure."
            } else {
                "$crcFailures page(s) failed CRC-32 validation (first at page $firstCrcFailurePage)."
            }
        )

        checks += OggOpusCheckItem(
            id = "bos_eos_flags",
            label = "BOS / EOS Boundary Flags",
            status = when {
                firstPageBos && lastPageEos -> OggOpusCheckStatus.PASS
                firstPageBos -> OggOpusCheckStatus.WARN
                else -> OggOpusCheckStatus.FAIL
            },
            detail = "BOS (0x02) on page 0=${firstPageBos}, EOS (0x04) on final page=${lastPageEos}."
        )

        val headPacket = completedPackets.getOrNull(0)
        val hasOpusHead = headPacket != null &&
            headPacket.size >= 19 &&
            matchesAt(headPacket, 0, OPUS_HEAD_MAGIC)

        var opusVersion = 0
        var channelCount = 0
        var preSkip = 0
        var inputSampleRateHz = 0
        var mappingFamily = -1

        if (hasOpusHead) {
            val buf = ByteBuffer.wrap(headPacket!!).order(ByteOrder.LITTLE_ENDIAN)
            opusVersion = buf.get(8).toInt() and 0xFF
            channelCount = buf.get(9).toInt() and 0xFF
            preSkip = buf.getShort(10).toInt() and 0xFFFF
            inputSampleRateHz = buf.getInt(12)
            mappingFamily = buf.get(18).toInt() and 0xFF
        }

        checks += OggOpusCheckItem(
            id = "opus_head",
            label = "OpusHead ID Header",
            status = if (hasOpusHead && opusVersion == 1) OggOpusCheckStatus.PASS else OggOpusCheckStatus.FAIL,
            detail = if (hasOpusHead) {
                "OpusHead v$opusVersion • preSkip=$preSkip • mappingFamily=$mappingFamily"
            } else {
                "Packet 0 missing valid 19-byte 'OpusHead' header."
            }
        )

        val isMono = channelCount == 1
        checks += OggOpusCheckItem(
            id = "mono_channels",
            label = "Mono Voice Channel Count",
            status = when {
                !hasOpusHead -> OggOpusCheckStatus.FAIL
                isMono -> OggOpusCheckStatus.PASS
                else -> OggOpusCheckStatus.WARN
            },
            detail = if (hasOpusHead) {
                if (isMono) "1 channel (Mono) — matches WhatsApp PTT voice notes."
                else "$channelCount channels detected — WhatsApp expects 1 mono channel for voice notes."
            } else {
                "Unknown channel count (missing OpusHead)."
            }
        )

        val sampleRateValid = inputSampleRateHz in listOf(8000, 12000, 16000, 24000, 48000)
        checks += OggOpusCheckItem(
            id = "sample_rate",
            label = "Input Sample Rate",
            status = when {
                !hasOpusHead -> OggOpusCheckStatus.FAIL
                inputSampleRateHz == 16000 -> OggOpusCheckStatus.PASS
                sampleRateValid -> OggOpusCheckStatus.WARN
                else -> OggOpusCheckStatus.FAIL
            },
            detail = if (hasOpusHead) {
                if (inputSampleRateHz == 16000) {
                    "16000 Hz input sample rate (matches WhatsApp voice-note baseline)."
                } else {
                    "${inputSampleRateHz} Hz input sample rate (Opus native 48 kHz internal; 16000 Hz preferred for WhatsApp PTT)."
                }
            } else {
                "Sample rate unavailable."
            }
        )

        val tagsPacket = completedPackets.getOrNull(1)
        val hasOpusTags = tagsPacket != null &&
            tagsPacket.size >= 16 &&
            matchesAt(tagsPacket, 0, OPUS_TAGS_MAGIC)
        val vendorString = if (hasOpusTags) {
            val vendorLen = ByteBuffer.wrap(tagsPacket!!, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (vendorLen in 0..(tagsPacket.size - 12)) {
                String(tagsPacket, 12, vendorLen, Charsets.UTF_8)
            } else ""
        } else ""

        checks += OggOpusCheckItem(
            id = "opus_tags",
            label = "OpusTags Comment Header",
            status = if (hasOpusTags) OggOpusCheckStatus.PASS else OggOpusCheckStatus.FAIL,
            detail = if (hasOpusTags) {
                "Valid 'OpusTags' packet (vendor='${vendorString.ifBlank { "unspecified" }}')."
            } else {
                "Packet 1 missing 'OpusTags' header."
            }
        )

        val audioPackets = if (completedPackets.size > 2) completedPackets.subList(2, completedPackets.size) else emptyList()
        val audioDataPackets = audioPackets.size
        val validTocPackets = audioPackets.count { OggOpusMuxer.parseOpusPacketSamples48k(it) > 0 }
        val audioDataPages = (pageCount - 2).coerceAtLeast(0)
        checks += OggOpusCheckItem(
            id = "audio_frames",
            label = "Encoded Opus Audio Frames",
            status = if (audioDataPackets >= 1 && validTocPackets == audioDataPackets) {
                OggOpusCheckStatus.PASS
            } else {
                OggOpusCheckStatus.FAIL
            },
            detail = if (audioDataPackets >= 1 && validTocPackets == audioDataPackets) {
                "$audioDataPackets valid Opus audio packet(s) across $audioDataPages data page(s) (${bytes.size} bytes total)."
            } else if (audioDataPackets == 0) {
                "No encoded Opus audio frames found after OpusHead/OpusTags."
            } else {
                "Found $audioDataPackets packet(s), but ${audioDataPackets - validTocPackets} had invalid Opus TOC framing."
            }
        )

        val finalGranulePos = pageGranules.lastOrNull() ?: 0L
        val headerGranulesZero = pageGranules.size >= 2 && pageGranules[0] == 0L && pageGranules[1] == 0L
        var monotonicAudioGranules = true
        var prevAudioGranule = 0L
        for (i in 2 until pageGranules.size) {
            val gp = pageGranules[i]
            if (gp <= 0L || gp < prevAudioGranule) {
                monotonicAudioGranules = false
                break
            }
            prevAudioGranule = gp
        }
        val playableSamples48k = (finalGranulePos - preSkip).coerceAtLeast(0L)
        val estimatedDurationMs = (playableSamples48k * 1000L) / 48_000L
        val granulePositionsValid = isValidOggContainer &&
            headerGranulesZero &&
            pageGranules.size >= 3 &&
            monotonicAudioGranules &&
            finalGranulePos > preSkip

        checks += OggOpusCheckItem(
            id = "granule_positions",
            label = "48 kHz Granule Timing",
            status = if (granulePositionsValid) OggOpusCheckStatus.PASS else OggOpusCheckStatus.FAIL,
            detail = if (granulePositionsValid) {
                "Final granule=$finalGranulePos (preSkip=$preSkip -> ${estimatedDurationMs} ms playable audio)."
            } else {
                "Invalid 48 kHz Ogg granule positions (final=$finalGranulePos, headerZero=$headerGranulesZero, monotonic=$monotonicAudioGranules)."
            }
        )

        val meetsSpec = extensionValid &&
            isValidOggContainer &&
            allCrcValid &&
            firstPageBos &&
            lastPageEos &&
            hasOpusHead &&
            opusVersion == 1 &&
            channelCount == 1 &&
            sampleRateValid &&
            hasOpusTags &&
            audioDataPackets >= 1 &&
            validTocPackets == audioDataPackets &&
            granulePositionsValid

        val summary = if (meetsSpec) {
            "PASS: Valid Ogg/Opus voice-note structure ($pageCount pages, $audioDataPackets audio packets, ${estimatedDurationMs}ms @ ${inputSampleRateHz}Hz mono)."
        } else {
            val failedLabels = checks.filter { it.status == OggOpusCheckStatus.FAIL }.joinToString { it.label }
            "CHECK FAILED: ${failedLabels.ifBlank { "Container/codec mismatch for WhatsApp OGG/Opus voice-note spec." }}"
        }

        return OggOpusStructureReport(
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            extensionValid = extensionValid,
            oggPageCount = pageCount,
            hasBosFlag = firstPageBos,
            hasEosFlag = lastPageEos,
            hasOpusHead = hasOpusHead,
            opusVersion = opusVersion,
            channelCount = channelCount,
            preSkip = preSkip,
            inputSampleRateHz = inputSampleRateHz,
            mappingFamily = mappingFamily,
            hasOpusTags = hasOpusTags,
            vendorString = vendorString,
            audioDataPageCount = audioDataPages,
            audioDataPacketCount = audioDataPackets,
            allCrcValid = allCrcValid,
            granulePositionsValid = granulePositionsValid,
            finalGranulePos = finalGranulePos,
            estimatedDurationMs = estimatedDurationMs,
            checks = checks,
            isValidOggContainer = isValidOggContainer,
            meetsWhatsAppVoiceNoteSpec = meetsSpec,
            summary = summary
        )
    }

    private fun emptyErrorReport(
        fileName: String,
        fileSizeBytes: Long,
        reason: String
    ): OggOpusStructureReport {
        return OggOpusStructureReport(
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            extensionValid = fileName.endsWith(".ogg", ignoreCase = true) || fileName.endsWith(".opus", ignoreCase = true),
            oggPageCount = 0,
            hasBosFlag = false,
            hasEosFlag = false,
            hasOpusHead = false,
            opusVersion = 0,
            channelCount = 0,
            preSkip = 0,
            inputSampleRateHz = 0,
            mappingFamily = -1,
            hasOpusTags = false,
            vendorString = "",
            audioDataPageCount = 0,
            audioDataPacketCount = 0,
            allCrcValid = false,
            granulePositionsValid = false,
            finalGranulePos = 0L,
            estimatedDurationMs = 0L,
            checks = listOf(
                OggOpusCheckItem(
                    id = "file_read",
                    label = "Ogg/Opus Container Check",
                    status = OggOpusCheckStatus.FAIL,
                    detail = reason
                )
            ),
            isValidOggContainer = false,
            meetsWhatsAppVoiceNoteSpec = false,
            summary = reason
        )
    }

    private fun matchesAt(source: ByteArray, offset: Int, target: ByteArray): Boolean {
        if (offset + target.size > source.size) return false
        for (i in target.indices) {
            if (source[offset + i] != target[i]) return false
        }
        return true
    }
}
