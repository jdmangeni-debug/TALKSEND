package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.PocContainerOption
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.DeepTealContainer
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElevatedPlumCard
import com.example.ui.theme.MidnightPlum
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.OnDeepTeal
import com.example.ui.theme.OnRoseErrorContainer
import com.example.ui.theme.RoseError
import com.example.ui.theme.RoseErrorContainer
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.SubtlePlumStroke
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmAmber
import com.example.whatsapp.OggOpusCheckStatus
import com.example.whatsapp.OggOpusStructureReport
import kotlinx.coroutines.launch

private data class OggRequirementSpec(
    val title: String,
    val badge: String,
    val detail: String
)

private data class OggFailureReason(
    val symptom: String,
    val causeAndFix: String
)

private val RequiredOggOpusSpecs = listOf(
    OggRequirementSpec(
        title = "Extension & WhatsApp PTT Naming",
        badge = ".ogg / .opus",
        detail = "File must end in .ogg or .opus. The PoC generates WhatsApp-style PTT names (PTT-YYYYMMDD-WAxxxx.ogg)."
    ),
    OggRequirementSpec(
        title = "OggS Page Capture & Stream v0",
        badge = "OggS • >= 3 pages",
        detail = "Must begin at byte 0 with 'OggS' magic, stream version 0, contiguous page sequence numbers, and at least 3 pages (head, tags, audio)."
    ),
    OggRequirementSpec(
        title = "BOS & EOS Boundary Flags",
        badge = "0x02 / 0x04",
        detail = "Page 0 must carry BOS (0x02) and the final page must carry EOS (0x04). Missing BOS fails verification; missing EOS emits a warning."
    ),
    OggRequirementSpec(
        title = "OpusHead Identification Packet",
        badge = "Packet 0 • >= 19B",
        detail = "First packet must start with 'OpusHead', Opus version 1, and mapping family 0."
    ),
    OggRequirementSpec(
        title = "Strict Mono Channel Count",
        badge = "1 Channel (Mono)",
        detail = "WhatsApp voice notes require 1 mono channel. Stereo (2 ch) or multi-channel streams trigger a warning and fail PTT spec compliance."
    ),
    OggRequirementSpec(
        title = "Input Sample Rate",
        badge = "16,000 Hz PTT",
        detail = "16,000 Hz is the WhatsApp PTT baseline (PASS). Other valid Opus rates (8/12/24/48 kHz) raise a warning; any other rate fails."
    ),
    OggRequirementSpec(
        title = "OpusTags & Encoded Audio Frames",
        badge = "Packet 1 + Data",
        detail = "Packet 1 (>= 16B) must start with 'OpusTags', followed by at least 1 valid RFC 6716 Opus audio data packet."
    ),
    OggRequirementSpec(
        title = "Ogg CRC-32 & 48 kHz Granule Timing",
        badge = "CRC-32 + Granule",
        detail = "Every OggS page must pass RFC 3533 CRC-32 checksum validation, and audio pages must carry monotonic 48 kHz granule positions (> pre-skip) so WhatsApp recipients can decode and play the bubble."
    )
)

private val CommonOggFailureReasons = listOf(
    OggFailureReason(
        symptom = "Selected M4A/AAC (.m4a) container",
        causeAndFix = "Produces an MPEG-4 AAC stream instead of Ogg/Opus, failing both Voice-Note Extension and 'Missing OggS capture pattern'. Switch Step 1 back to OGG/Opus (.ogg PTT)."
    ),
    OggFailureReason(
        symptom = "Device running below Android 10 (API < 29)",
        causeAndFix = "Android's MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG requires API 29+. Older OS levels fall back to M4A/AAC, which fails OGG verification."
    ),
    OggFailureReason(
        symptom = "Stereo (2ch) or unsupported sample rate",
        causeAndFix = "External or multi-channel sources fail the strict 1-channel Mono check, and non-Opus rates (outside 8/12/16/24/48 kHz) fail sample-rate validation."
    ),
    OggFailureReason(
        symptom = "Truncated stream or missing EOS / audio frames",
        causeAndFix = "Empty recordings or prematurely closed streams omit the EOS (0x04) page flag or contain 0 Opus frames after OpusHead/OpusTags."
    ),
    OggFailureReason(
        symptom = "Passes verifier yet WhatsApp shows a track attachment",
        causeAndFix = "Even when all binary OGG/Opus checks PASS, public ACTION_SEND shares cannot force WhatsApp or WhatsApp Business (com.whatsapp.w4b) to render a green PTT bubble if that build restricts external shares or misses FLAG_GRANT_READ_URI_PERMISSION."
    )
)

/**
 * Accessible Material 3 TooltipBox + RichTooltip trigger button for the WhatsApp PoC tester.
 * Long-press/hover displays an inline RichTooltip overlay; tapping opens the full requirements modal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OggOpusHelpTriggerButton(
    onOpenFullHelp: () -> Unit,
    modifier: Modifier = Modifier,
    compactLabel: String? = null,
    buttonTestTag: String = "poc_ogg_help_button"
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val coroutineScope = rememberCoroutineScope()

    TooltipBox(
        positionProvider = TooltipDefaults.rememberRichTooltipPositionProvider(),
        tooltip = {
            RichTooltip(
                title = {
                    Text(
                        text = "OGG/Opus PTT File Requirements",
                        style = MaterialTheme.typography.titleSmall,
                        color = AcousticCyan
                    )
                },
                action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                tooltipState.dismiss()
                                onOpenFullHelp()
                            },
                            modifier = Modifier.testTag("poc_tooltip_open_guide_button")
                        ) {
                            Text("Open Full Guide", color = AcousticCyan)
                        }
                        TextButton(onClick = { tooltipState.dismiss() }) {
                            Text("Dismiss", color = SoftLavender)
                        }
                    }
                },
                colors = TooltipDefaults.richTooltipColors(
                    containerColor = ElevatedPlumCard,
                    contentColor = TextSecondary,
                    titleContentColor = AcousticCyan,
                    actionContentColor = AcousticCyan
                ),
                modifier = Modifier.testTag("poc_ogg_rich_tooltip")
            ) {
                Text(
                    text = "Requires .ogg/.opus container, OggS framing (v0, >=3 pages), BOS/EOS flags, OpusHead v1 (1ch Mono, 16 kHz preferred), OpusTags, and >=1 Opus audio packet. M4A/AAC, stereo, or API < 29 muxing will fail.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        },
        state = tooltipState,
        modifier = modifier
    ) {
        if (compactLabel != null) {
            Surface(
                onClick = onOpenFullHelp,
                shape = RoundedCornerShape(999.dp),
                color = DeepTealContainer.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.55f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(buttonTestTag)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "Open OGG/Opus file requirements help",
                        tint = AcousticCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = compactLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = OnDeepTeal
                    )
                }
            }
        } else {
            IconButton(
                onClick = onOpenFullHelp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(buttonTestTag)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = "OGG/Opus file requirements help",
                    tint = AcousticCyan
                )
            }
        }
    }

    // Also allow quick peek helper if needed via tooltipState in future; keep coroutineScope cleanly bound
    @Suppress("UNUSED_EXPRESSION")
    coroutineScope
}

/**
 * Full-overlay modal dialog explaining every OggOpusVerifier requirement and common failure causes.
 */
@Composable
fun OggOpusRequirementsHelpOverlay(
    selectedContainer: PocContainerOption,
    oggMuxerSupported: Boolean,
    apiLevel: Int,
    currentReport: OggOpusStructureReport?,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MidnightPlum,
                border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.45f)),
                tonalElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .heightIn(max = 680.dp)
                    .testTag("poc_help_overlay_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ElevatedPlumCard)
                            .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(DeepTealContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = AcousticCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "OGG/Opus File Requirements",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Why files pass or fail WhatsApp PTT verification",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("poc_help_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close OGG/Opus help overlay",
                                tint = SoftLavender
                            )
                        }
                    }

                    // Scrollable Body
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp)
                    ) {
                        // Contextual Live Status Card
                        ContextualPocDiagnosticBanner(
                            selectedContainer = selectedContainer,
                            oggMuxerSupported = oggMuxerSupported,
                            apiLevel = apiLevel,
                            currentReport = currentReport
                        )

                        // Section 1: Exact Verifier Requirements
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = AcousticCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Required OGG/Opus Spec (9 Checks)",
                                style = MaterialTheme.typography.titleSmall,
                                color = AcousticCyan
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RequiredOggOpusSpecs.forEach { spec ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = DeepPlumSurface,
                                    border = BorderStroke(1.dp, SubtlePlumStroke),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = spec.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = TextPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = ObsidianVoid.copy(alpha = 0.75f),
                                                border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = spec.badge,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                    color = SoftLavender,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = spec.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        // Section 2: Why Certain Files Fail
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = WarmAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Why Certain Files Fail",
                                style = MaterialTheme.typography.titleSmall,
                                color = WarmAmber
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CommonOggFailureReasons.forEach { failure ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ElevatedPlumCard.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = WarmAmber,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .padding(top = 2.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = failure.symptom,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = WarmAmber
                                            )
                                            Text(
                                                text = failure.causeAndFix,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Tip: Long-press any (?) help icon in the PoC tab for a quick spec tooltip, or tap it anytime for this full troubleshooting guide.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }

                    // Footer Action
                    Surface(
                        color = ElevatedPlumCard,
                        border = BorderStroke(1.dp, SubtlePlumStroke.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AcousticCyan,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                                .height(48.dp)
                                .testTag("poc_help_done_button")
                        ) {
                            Text("Got It")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextualPocDiagnosticBanner(
    selectedContainer: PocContainerOption,
    oggMuxerSupported: Boolean,
    apiLevel: Int,
    currentReport: OggOpusStructureReport?
) {
    val failedChecks = currentReport?.checks?.filter { it.status == OggOpusCheckStatus.FAIL }.orEmpty()
    val warnChecks = currentReport?.checks?.filter { it.status == OggOpusCheckStatus.WARN }.orEmpty()

    when {
        currentReport != null && failedChecks.isNotEmpty() -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = RoseErrorContainer.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, RoseError.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = RoseError,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Current File Failed (${currentReport.fileName})",
                            style = MaterialTheme.typography.labelLarge,
                            color = RoseError
                        )
                        Text(
                            text = "Failing check(s): ${failedChecks.joinToString { it.label }}. ${failedChecks.first().detail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnRoseErrorContainer
                        )
                    }
                }
            }
        }

        currentReport != null && !currentReport.meetsWhatsAppVoiceNoteSpec -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ElevatedPlumCard,
                border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = WarmAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Spec Warning on ${currentReport.fileName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = WarmAmber
                        )
                        Text(
                            text = warnChecks.firstOrNull()?.detail
                                ?: "Channels=${currentReport.channelCount}, Rate=${currentReport.inputSampleRateHz}Hz. WhatsApp PTT expects 1ch Mono at 16,000 Hz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        !oggMuxerSupported -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ElevatedPlumCard,
                border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = WarmAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Device API $apiLevel Detected (< Android 10)",
                            style = MaterialTheme.typography.labelLarge,
                            color = WarmAmber
                        )
                        Text(
                            text = "MUXER_OUTPUT_OGG requires API 29+. Generated files on this device fall back to M4A/AAC and will fail OggS container checks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        !selectedContainer.useOggOpus -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ElevatedPlumCard,
                border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = WarmAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "M4A/AAC Container Currently Selected",
                            style = MaterialTheme.typography.labelLarge,
                            color = WarmAmber
                        )
                        Text(
                            text = "M4A/AAC (.m4a) is an intentional fallback test and will fail Step 2 OGG/Opus verification. Select OGG/Opus (.ogg PTT) for a passing PTT structure.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        currentReport != null && currentReport.meetsWhatsAppVoiceNoteSpec -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DeepTealContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = AcousticCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Current File Meets All 9 Checks",
                            style = MaterialTheme.typography.labelLarge,
                            color = AcousticCyan
                        )
                        Text(
                            text = "${currentReport.fileName} passed OggS framing, BOS/EOS, OpusHead mono, OpusTags, and encoded audio frames.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnDeepTeal
                        )
                    }
                }
            }
        }
    }
}
