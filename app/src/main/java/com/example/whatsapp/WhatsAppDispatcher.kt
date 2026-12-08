package com.example.whatsapp

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.model.PocVariant
import com.example.data.model.WhatsAppTargetApp
import java.io.File

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WhatsAppEnvironmentStatus(
    val whatsappInstalled: Boolean,
    val whatsappBusinessInstalled: Boolean,
    val oggMuxerSupported: Boolean,
    val apiLevel: Int,
    val whatsappAudioReady: Boolean = whatsappInstalled,
    val whatsappBusinessAudioReady: Boolean = whatsappBusinessInstalled
)

data class IntentFlagDiagnostic(
    val flagName: String,
    val bitMask: Int,
    val hexMask: String,
    val isSet: Boolean,
    val note: String
)

data class IntentDiagnosticReport(
    val phase: String,
    val timestampLabel: String,
    val rawFlagsValue: Int,
    val rawFlagsHex: String,
    val activeFlagNames: List<String>,
    val flagDiagnostics: List<IntentFlagDiagnostic>,
    val targetPackage: String,
    val targetAppVersionName: String?,
    val targetAppVersionCode: Long?,
    val mimeType: String,
    val exactMimeMatches: Boolean,
    val baseMimeMatches: Boolean,
    val resolvedActivities: List<String>,
    val uriScheme: String,
    val uriAuthority: String,
    val clipDataAttached: Boolean,
    val clipDataItemCount: Int,
    val explicitGrantAttempted: Boolean,
    val explicitGrantSucceeded: Boolean,
    val explicitGrantError: String?,
    val debugHints: List<String>,
    val formattedLog: String
)

data class PreparedWhatsAppIntent(
    val intent: Intent,
    val action: String,
    val targetApp: WhatsAppTargetApp,
    val targetPackage: String,
    val targetAppInstalled: Boolean,
    val canResolveTargetActivity: Boolean,
    val mimeType: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val contentUri: String,
    val hasClipDataUri: Boolean,
    val hasReadUriGrantFlag: Boolean,
    val jidExtra: String?,
    val checklistSummary: String,
    val diagnosticReport: IntentDiagnosticReport
)

data class WhatsAppDispatchResult(
    val launched: Boolean,
    val contentUri: String,
    val mimeType: String,
    val targetPackage: String,
    val message: String,
    val diagnosticReport: IntentDiagnosticReport? = null
)

class WhatsAppDispatcher(private val context: Context) {

    fun inspectEnvironment(): WhatsAppEnvironmentStatus {
        val waInstalled = isPackageInstalled(WHATSAPP_PACKAGE)
        val wabInstalled = isPackageInstalled(WHATSAPP_BUSINESS_PACKAGE)
        val waAudioReady = waInstalled && canHandleAudioSend(WHATSAPP_PACKAGE)
        val wabAudioReady = wabInstalled && canHandleAudioSend(WHATSAPP_BUSINESS_PACKAGE)
        val hasOpusEncoder = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, ignoreCase = true) }
            }
        } catch (_: Exception) {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        }
        return WhatsAppEnvironmentStatus(
            whatsappInstalled = waInstalled,
            whatsappBusinessInstalled = wabInstalled,
            oggMuxerSupported = hasOpusEncoder || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
            apiLevel = Build.VERSION.SDK_INT,
            whatsappAudioReady = waAudioReady,
            whatsappBusinessAudioReady = wabAudioReady
        )
    }

    fun isPackageInstalled(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return getPackageVersionInfo(packageName) != null
    }

    private fun getPackageVersionInfo(packageName: String): Pair<String?, Long>? {
        if (packageName.isBlank()) return null
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            info.versionName to code
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun queryActivitiesForMime(packageName: String, mimeType: String): List<String> {
        val probe = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            if (packageName.isNotBlank()) {
                `package` = packageName
            }
        }
        return try {
            val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(
                    probe,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }
            matches.mapNotNull { it.activityInfo?.name }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun canHandleAudioSend(packageName: String, mimeType: String? = null): Boolean {
        if (packageName.isBlank()) return true
        val mimeCandidates = if (!mimeType.isNullOrBlank()) {
            listOf(mimeType, mimeType.substringBefore(';').trim(), "audio/*").distinct()
        } else {
            listOf("audio/ogg", "audio/ogg; codecs=opus", "audio/*")
        }
        return mimeCandidates.any { candidate ->
            queryActivitiesForMime(packageName, candidate).isNotEmpty()
        }
    }

    fun resolveBestOggMimeType(targetApp: WhatsAppTargetApp): String {
        val pkg = targetApp.packageName
        if (pkg.isBlank()) return "audio/ogg; codecs=opus"
        return if (queryActivitiesForMime(pkg, "audio/ogg; codecs=opus").isNotEmpty()) {
            "audio/ogg; codecs=opus"
        } else {
            "audio/ogg"
        }
    }

    fun inspectIntentFlags(flags: Int): List<IntentFlagDiagnostic> {
        return KNOWN_INTENT_FLAGS.map { def ->
            val isSet = (flags and def.bitMask) != 0
            IntentFlagDiagnostic(
                flagName = def.name,
                bitMask = def.bitMask,
                hexMask = String.format(Locale.US, "0x%08X", def.bitMask),
                isSet = isSet,
                note = def.note
            )
        }
    }

    fun buildIntentDiagnosticReport(
        intent: Intent,
        phase: String,
        targetPackage: String,
        contentUri: Uri,
        fileName: String,
        fileSizeBytes: Long,
        explicitGrantAttempted: Boolean = false,
        explicitGrantSucceeded: Boolean = false,
        explicitGrantError: String? = null
    ): IntentDiagnosticReport {
        val rawFlags = intent.flags
        val rawFlagsHex = String.format(Locale.US, "0x%08X", rawFlags)
        val flagDiagnostics = inspectIntentFlags(rawFlags)
        val activeFlagNames = flagDiagnostics.filter { it.isSet }.map { it.flagName }

        val versionInfo = if (targetPackage.isNotBlank()) getPackageVersionInfo(targetPackage) else null
        val mimeType = intent.type.orEmpty()
        val baseMime = mimeType.substringBefore(';').trim()
        val exactActivities = queryActivitiesForMime(targetPackage, mimeType)
        val baseActivities = if (baseMime != mimeType && baseMime.isNotBlank()) {
            queryActivitiesForMime(targetPackage, baseMime)
        } else {
            exactActivities
        }
        val combinedActivities = (exactActivities + baseActivities).distinct()
        val exactMimeMatches = exactActivities.isNotEmpty()
        val baseMimeMatches = baseActivities.isNotEmpty()

        val clipData = intent.clipData
        val clipCount = clipData?.itemCount ?: 0
        val clipMimes = buildList {
            val desc = clipData?.description
            if (desc != null) {
                for (i in 0 until desc.mimeTypeCount) {
                    add(desc.getMimeType(i))
                }
            }
        }

        val hasReadGrantFlag = (rawFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
        val hasNewTaskFlag = (rawFlags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0

        val hints = mutableListOf<String>()
        if (!hasReadGrantFlag) {
            hints += "CRITICAL: FLAG_GRANT_READ_URI_PERMISSION is NOT set; WhatsApp will get SecurityException reading EXTRA_STREAM."
        }
        if (contentUri.scheme != "content") {
            hints += "CRITICAL: URI scheme is '${contentUri.scheme}'; expected FileProvider 'content://' URI."
        }
        if (clipData == null || clipCount == 0) {
            hints += "WARNING: ClipData is missing; some Android versions only propagate URI read grants when ClipData matches EXTRA_STREAM."
        }
        if (!hasNewTaskFlag) {
            hints += "INFO: FLAG_ACTIVITY_NEW_TASK is unset; launching from non-Activity context may fail."
        }
        if (targetPackage.isNotBlank() && versionInfo == null) {
            hints += "TARGET MISSING: Package $targetPackage is not installed on this device."
        } else if (targetPackage.isNotBlank() && !exactMimeMatches && baseMimeMatches) {
            hints += "MIME FILTER MISMATCH: $targetPackage rejected strict '$mimeType' in queryIntentActivities, but accepted stripped '$baseMime'."
        } else if (targetPackage.isNotBlank() && !exactMimeMatches && !baseMimeMatches) {
            hints += "NO RECEIVER MATCH: $targetPackage did not resolve ACTION_SEND for '$mimeType' or '$baseMime'."
        }
        if (explicitGrantAttempted && !explicitGrantSucceeded) {
            hints += "EXPLICIT GRANT FAILED: grantUriPermission() threw '${explicitGrantError ?: "unknown error"}'."
        }
        if (hints.isEmpty()) {
            hints += "All critical Intent flags, ClipData grant propagation, and FileProvider URI checks passed."
        }

        val timestamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val formattedLog = buildString {
            appendLine("[$timestamp] [$phase] WhatsApp Intent Diagnostics")
            appendLine("  Target: ${targetPackage.ifBlank { "<System Chooser>" }} (ver=${versionInfo?.first ?: "N/A"}, code=${versionInfo?.second ?: -1L})")
            appendLine("  Action: ${intent.action} | File: $fileName ($fileSizeBytes B)")
            appendLine("  MIME: '$mimeType' (exactMatch=$exactMimeMatches, baseMatch=$baseMimeMatches)")
            appendLine("  Intent.flags: $rawFlagsHex (dec=$rawFlags) -> [${activeFlagNames.joinToString(", ").ifBlank { "NONE" }}]")
            flagDiagnostics.forEach { entry ->
                appendLine("    - ${entry.flagName} (${entry.hexMask}): ${if (entry.isSet) "SET" else "UNSET"}")
            }
            appendLine("  URI: scheme=${contentUri.scheme}, auth=${contentUri.authority}")
            appendLine("  ClipData: attached=${clipData != null}, items=$clipCount, mimes=${clipMimes.joinToString(",")}")
            appendLine("  grantUriPermission(): attempted=$explicitGrantAttempted, succeeded=$explicitGrantSucceeded${explicitGrantError?.let { ", err=$it" } ?: ""}")
            if (combinedActivities.isNotEmpty()) {
                appendLine("  Resolved Activities: ${combinedActivities.joinToString(", ")}")
            }
            hints.forEach { hint ->
                appendLine("  * $hint")
            }
        }.trimEnd()

        return IntentDiagnosticReport(
            phase = phase,
            timestampLabel = timestamp,
            rawFlagsValue = rawFlags,
            rawFlagsHex = rawFlagsHex,
            activeFlagNames = activeFlagNames,
            flagDiagnostics = flagDiagnostics,
            targetPackage = targetPackage,
            targetAppVersionName = versionInfo?.first,
            targetAppVersionCode = versionInfo?.second,
            mimeType = mimeType,
            exactMimeMatches = exactMimeMatches,
            baseMimeMatches = baseMimeMatches,
            resolvedActivities = combinedActivities,
            uriScheme = contentUri.scheme.orEmpty(),
            uriAuthority = contentUri.authority.orEmpty(),
            clipDataAttached = clipData != null,
            clipDataItemCount = clipCount,
            explicitGrantAttempted = explicitGrantAttempted,
            explicitGrantSucceeded = explicitGrantSucceeded,
            explicitGrantError = explicitGrantError,
            debugHints = hints,
            formattedLog = formattedLog
        )
    }

    fun prepareAudioSendIntent(
        audioFile: File,
        mimeType: String,
        recipientPhone: String?,
        targetApp: WhatsAppTargetApp = WhatsAppTargetApp.WHATSAPP,
        targetPackageOverride: String? = null
    ): Result<PreparedWhatsAppIntent> {
        if (!audioFile.exists() || !audioFile.isFile) {
            return Result.failure(IllegalArgumentException("Audio file does not exist on disk."))
        }

        val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
        val contentUri: Uri = try {
            FileProvider.getUriForFile(context, authority, audioFile)
        } catch (e: Exception) {
            return Result.failure(
                IllegalStateException("FileProvider URI error for ${audioFile.name}: ${e.localizedMessage}", e)
            )
        }

        val requestedPkg = (targetPackageOverride ?: targetApp.packageName).trim()
        val effectiveTargetApp = when (requestedPkg) {
            WHATSAPP_BUSINESS_PACKAGE -> WhatsAppTargetApp.WHATSAPP_BUSINESS
            WHATSAPP_PACKAGE -> WhatsAppTargetApp.WHATSAPP
            else -> if (requestedPkg.isBlank()) WhatsAppTargetApp.SYSTEM_CHOOSER else targetApp
        }

        val digits = recipientPhone.orEmpty().filter { it.isDigit() }
        val jidExtra = if (digits.isNotBlank()) "${digits}@s.whatsapp.net" else null

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            // Attaching ClipData alongside FLAG_GRANT_READ_URI_PERMISSION ensures URI read grants propagate cleanly.
            clipData = ClipData.newRawUri("TalkSend Voice Note", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (jidExtra != null) {
                // Note: WhatsApp / WhatsApp Business may ignore `jid` on external audio ACTION_SEND intents.
                putExtra("jid", jidExtra)
            }
            if (requestedPkg.isNotBlank()) {
                `package` = requestedPkg
            }
        }

        val targetInstalled = requestedPkg.isBlank() || isPackageInstalled(requestedPkg)
        val canResolve = if (requestedPkg.isBlank()) {
            true
        } else {
            targetInstalled && canHandleAudioSend(requestedPkg, mimeType)
        }

        val hasReadFlag = (sendIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
        val hasClipData = sendIntent.clipData != null

        val report = buildIntentDiagnosticReport(
            intent = sendIntent,
            phase = "PREPARED",
            targetPackage = requestedPkg,
            contentUri = contentUri,
            fileName = audioFile.name,
            fileSizeBytes = audioFile.length()
        )
        Log.i(DIAG_TAG, report.formattedLog)

        val summary = buildString {
            append("ACTION_SEND • ")
            append(if (requestedPkg.isNotBlank()) "${effectiveTargetApp.label} ($requestedPkg)" else "System Share Chooser")
            append(" • MIME=$mimeType")
            append(" • flags=${report.rawFlagsHex}")
            append(" • File=${audioFile.name}")
            if (jidExtra != null) append(" • jid=$jidExtra")
            if (requestedPkg.isNotBlank() && !targetInstalled) {
                append(" • App not detected on this device (chooser fallback available)")
            }
        }

        return Result.success(
            PreparedWhatsAppIntent(
                intent = sendIntent,
                action = sendIntent.action ?: Intent.ACTION_SEND,
                targetApp = effectiveTargetApp,
                targetPackage = requestedPkg,
                targetAppInstalled = targetInstalled,
                canResolveTargetActivity = canResolve,
                mimeType = mimeType,
                fileName = audioFile.name,
                fileSizeBytes = audioFile.length(),
                contentUri = contentUri.toString(),
                hasClipDataUri = hasClipData,
                hasReadUriGrantFlag = hasReadFlag,
                jidExtra = jidExtra,
                checklistSummary = summary,
                diagnosticReport = report
            )
        )
    }

    fun launchPreparedIntent(
        prepared: PreparedWhatsAppIntent,
        useChooserFallback: Boolean = true
    ): WhatsAppDispatchResult {
        val uri = Uri.parse(prepared.contentUri)
        val requestedPkg = prepared.targetPackage
        val isInstalled = requestedPkg.isNotBlank() && isPackageInstalled(requestedPkg)

        return try {
            if (isInstalled) {
                var grantSucceeded = false
                var grantErr: String? = null
                try {
                    context.grantUriPermission(
                        requestedPkg,
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                    grantSucceeded = true
                } catch (e: Exception) {
                    grantErr = e.localizedMessage ?: e.javaClass.simpleName
                    Log.w(TAG, "Explicit grantUriPermission failed for $requestedPkg", e)
                }
                val dispatchReport = buildIntentDiagnosticReport(
                    intent = prepared.intent,
                    phase = "DISPATCHED",
                    targetPackage = requestedPkg,
                    contentUri = uri,
                    fileName = prepared.fileName,
                    fileSizeBytes = prepared.fileSizeBytes,
                    explicitGrantAttempted = true,
                    explicitGrantSucceeded = grantSucceeded,
                    explicitGrantError = grantErr
                )
                Log.i(DIAG_TAG, dispatchReport.formattedLog)

                context.startActivity(prepared.intent)
                val appLabel = if (requestedPkg == WHATSAPP_BUSINESS_PACKAGE) {
                    "WhatsApp Business"
                } else {
                    "WhatsApp"
                }
                WhatsAppDispatchResult(
                    launched = true,
                    contentUri = prepared.contentUri,
                    mimeType = prepared.mimeType,
                    targetPackage = requestedPkg,
                    message = "Handed off ${prepared.fileName} (${prepared.mimeType}) to $appLabel ($requestedPkg) via FileProvider.",
                    diagnosticReport = dispatchReport
                )
            } else if (useChooserFallback) {
                val chooserSource = Intent(prepared.intent).apply {
                    `package` = null
                }
                val chooser = Intent.createChooser(chooserSource, "Send Voice Note via TalkSend").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooserReport = buildIntentDiagnosticReport(
                    intent = chooser,
                    phase = "CHOOSER_FALLBACK",
                    targetPackage = requestedPkg,
                    contentUri = uri,
                    fileName = prepared.fileName,
                    fileSizeBytes = prepared.fileSizeBytes
                )
                Log.i(DIAG_TAG, chooserReport.formattedLog)

                context.startActivity(chooser)
                WhatsAppDispatchResult(
                    launched = true,
                    contentUri = prepared.contentUri,
                    mimeType = prepared.mimeType,
                    targetPackage = "System Chooser",
                    message = if (requestedPkg.isBlank()) {
                        "Opened Android share chooser for ${prepared.fileName} (${prepared.mimeType})."
                    } else {
                        "${prepared.targetApp.label} ($requestedPkg) not detected; opened Android share chooser (${prepared.mimeType})."
                    },
                    diagnosticReport = chooserReport
                )
            } else {
                val failReport = buildIntentDiagnosticReport(
                    intent = prepared.intent,
                    phase = "NOT_INSTALLED",
                    targetPackage = requestedPkg,
                    contentUri = uri,
                    fileName = prepared.fileName,
                    fileSizeBytes = prepared.fileSizeBytes
                )
                Log.w(DIAG_TAG, failReport.formattedLog)
                WhatsAppDispatchResult(
                    launched = false,
                    contentUri = prepared.contentUri,
                    mimeType = prepared.mimeType,
                    targetPackage = requestedPkg,
                    message = "${prepared.targetApp.label} ($requestedPkg) is not installed on this device.",
                    diagnosticReport = failReport
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to dispatch audio intent", e)
            val errorReport = buildIntentDiagnosticReport(
                intent = prepared.intent,
                phase = "DISPATCH_ERROR",
                targetPackage = requestedPkg,
                contentUri = uri,
                fileName = prepared.fileName,
                fileSizeBytes = prepared.fileSizeBytes,
                explicitGrantError = e.localizedMessage
            )
            Log.e(DIAG_TAG, errorReport.formattedLog)
            WhatsAppDispatchResult(
                launched = false,
                contentUri = prepared.contentUri,
                mimeType = prepared.mimeType,
                targetPackage = requestedPkg,
                message = e.localizedMessage ?: "Failed to start share intent.",
                diagnosticReport = errorReport
            )
        }
    }

    fun shareAudioToWhatsApp(
        audioFile: File,
        mimeType: String,
        recipientPhone: String?,
        targetApp: WhatsAppTargetApp = WhatsAppTargetApp.WHATSAPP,
        targetPackageOverride: String? = null,
        useChooserFallback: Boolean = true
    ): WhatsAppDispatchResult {
        val prepared = prepareAudioSendIntent(
            audioFile = audioFile,
            mimeType = mimeType,
            recipientPhone = recipientPhone,
            targetApp = targetApp,
            targetPackageOverride = targetPackageOverride
        )
        if (prepared.isFailure) {
            return WhatsAppDispatchResult(
                launched = false,
                contentUri = "",
                mimeType = mimeType,
                targetPackage = targetPackageOverride ?: targetApp.packageName,
                message = prepared.exceptionOrNull()?.localizedMessage ?: "Failed to prepare WhatsApp intent."
            )
        }
        return launchPreparedIntent(
            prepared = prepared.getOrThrow(),
            useChooserFallback = useChooserFallback
        )
    }

    fun dispatchPocVariant(
        audioFile: File,
        variant: PocVariant,
        recipientPhone: String?
    ): WhatsAppDispatchResult {
        val targetApp = when (variant.targetPackage) {
            WHATSAPP_BUSINESS_PACKAGE -> WhatsAppTargetApp.WHATSAPP_BUSINESS
            WHATSAPP_PACKAGE -> WhatsAppTargetApp.WHATSAPP
            else -> WhatsAppTargetApp.SYSTEM_CHOOSER
        }
        return shareAudioToWhatsApp(
            audioFile = audioFile,
            mimeType = variant.mimeType,
            recipientPhone = recipientPhone,
            targetApp = targetApp,
            targetPackageOverride = variant.targetPackage,
            useChooserFallback = variant.targetPackage.isBlank()
        )
    }

    private data class IntentFlagSpec(
        val name: String,
        val bitMask: Int,
        val note: String
    )

    companion object {
        private const val TAG = "WhatsAppDispatcher"
        const val DIAG_TAG = "WhatsAppPocDiag"
        const val WHATSAPP_PACKAGE = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

        private val KNOWN_INTENT_FLAGS = listOf(
            IntentFlagSpec(
                name = "FLAG_GRANT_READ_URI_PERMISSION",
                bitMask = Intent.FLAG_GRANT_READ_URI_PERMISSION,
                note = "Grants WhatsApp temporary read permission to EXTRA_STREAM / ClipData FileProvider URI."
            ),
            IntentFlagSpec(
                name = "FLAG_GRANT_WRITE_URI_PERMISSION",
                bitMask = Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                note = "Write grant (typically UNSET so target reads immutable OGG/Opus file)."
            ),
            IntentFlagSpec(
                name = "FLAG_GRANT_PERSISTABLE_URI_PERMISSION",
                bitMask = Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
                note = "Persistable grant (UNSET for FileProvider; FileProvider rejects persistable grants)."
            ),
            IntentFlagSpec(
                name = "FLAG_GRANT_PREFIX_URI_PERMISSION",
                bitMask = Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
                note = "Prefix grant matching (normally UNSET for single-file audio URIs)."
            ),
            IntentFlagSpec(
                name = "FLAG_ACTIVITY_NEW_TASK",
                bitMask = Intent.FLAG_ACTIVITY_NEW_TASK,
                note = "Starts WhatsApp / Business share handler in its task cleanly."
            ),
            IntentFlagSpec(
                name = "FLAG_ACTIVITY_CLEAR_TOP",
                bitMask = Intent.FLAG_ACTIVITY_CLEAR_TOP,
                note = "Clears top activities in existing target task (optional)."
            ),
            IntentFlagSpec(
                name = "FLAG_ACTIVITY_NO_HISTORY",
                bitMask = Intent.FLAG_ACTIVITY_NO_HISTORY,
                note = "Keep UNSET so user stays in WhatsApp composer screen."
            )
        )
    }
}
