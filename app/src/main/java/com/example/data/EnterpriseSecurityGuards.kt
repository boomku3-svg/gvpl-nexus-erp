package com.example.data

import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class StepUpSensitivity {
    LOW,
    PIN_OR_REAUTH,
    STRICT_ADMIN_REAUTH
}

enum class StepUpChallengeType {
    NONE,
    PIN,
    GOOGLE_REAUTH,
    DENIED
}

data class StepUpDecision(
    val required: StepUpChallengeType,
    val reason: String
)

enum class UploadFileKind {
    PDF,
    PNG,
    JPEG,
    WEBP,
    JSON
}

data class OutboundUrlCheckResult(
    val allowed: Boolean,
    val normalizedUrl: String = "",
    val reason: String = ""
)

data class UploadValidationResult(
    val valid: Boolean,
    val detectedKind: UploadFileKind? = null,
    val reason: String = ""
)

data class SignedBridgeEnvelope(
    val timestampMs: Long,
    val nonce: String,
    val signatureHex: String,
    val payloadJson: String
)

data class BridgeReplayResult(
    val accepted: Boolean,
    val reason: String = ""
)

/**
 * Shared enterprise security guards (100% parity with desktop-web/src/lib/enterpriseSecurityGuards.ts):
 * - Uniform authentication error messages (prevents account enumeration)
 * - Action-sensitive Step-Up policy (PBKDF2 PIN or Google Re-Auth)
 * - Outbound URL / SSRF egress allowlist validator
 * - Magic-byte + MIME + extension + size file upload validator
 * - Centralized secret scrubbing across logs/diagnostics/crash reports
 * - HMAC-SHA256 + timestamp window + nonce deduplication for bridge/webhook replay protection
 * - Safe CSV cell formula-injection neutralizer
 */
object EnterpriseSecurityGuards {

    val DEFAULT_TRUSTED_OUTBOUND_HOSTS: Set<String> = setOf(
        "generativelanguage.googleapis.com",
        "integrate.api.nvidia.com",
        "openrouter.ai",
        "api.github.com",
        "github.com",
        "raw.githubusercontent.com",
        "objects.githubusercontent.com",
        "www.googleapis.com",
        "upload.googleapis.com",
        "accounts.google.com",
        "oauth2.googleapis.com",
        "firestore.googleapis.com",
        "identitytoolkit.googleapis.com",
        "securetoken.googleapis.com",
        "drive.google.com",
        "api.gst.gov.in",
        "services.gst.gov.in",
        "sheet.gstincheck.co.in",
        "www.fast2sms.com"
    )

    private val METADATA_HOSTS = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata.google",
        "metadata.azure.com",
        "100.100.100.200"
    )

    private val SECRET_PATTERNS = listOf(
        Regex("""ghp_[A-Za-z0-9_]{8,}"""),
        Regex("""github_pat_[A-Za-z0-9_]{8,}"""),
        Regex("""nvapi-[A-Za-z0-9_-]{8,}"""),
        Regex("""sk-or-v1-[A-Za-z0-9_-]{8,}"""),
        Regex("""sk-or-[A-Za-z0-9_-]{8,}"""),
        Regex("""sk-[A-Za-z0-9_-]{12,}"""),
        Regex("""AIza[0-9A-Za-z_-]{12,}""")
    )

    private val HEADER_KEY_PARAM_REGEX = Regex(
        """([?&]key=|x-goog-api-key[:=]\s*)[A-Za-z0-9._\-]{8,}""",
        RegexOption.IGNORE_CASE
    )
    private val BEARER_REGEX = Regex("""(Bearer\s+)[A-Za-z0-9._\-]{10,}""", RegexOption.IGNORE_CASE)
    private val PASSWORD_PIN_REGEX = Regex(
        """\b(password|passcode|pin|secret|token)\s*[:=]\s*([^\s,;}"']+)""",
        RegexOption.IGNORE_CASE
    )

    fun resolveStepUpDecision(
        action: String,
        sensitivity: StepUpSensitivity,
        hasPinConfigured: Boolean,
        isAdmin: Boolean
    ): StepUpDecision {
        return when (sensitivity) {
            StepUpSensitivity.LOW -> StepUpDecision(StepUpChallengeType.NONE, "Role permission sufficient.")
            StepUpSensitivity.PIN_OR_REAUTH -> {
                if (hasPinConfigured) {
                    StepUpDecision(StepUpChallengeType.PIN, "Verify App Lock PIN before $action.")
                } else {
                    StepUpDecision(StepUpChallengeType.GOOGLE_REAUTH, "Re-authenticate Google session before $action.")
                }
            }
            StepUpSensitivity.STRICT_ADMIN_REAUTH -> {
                if (!isAdmin) {
                    StepUpDecision(StepUpChallengeType.DENIED, "Administrator privileges required for $action.")
                } else if (hasPinConfigured) {
                    StepUpDecision(StepUpChallengeType.PIN, "Admin PIN verification required before $action.")
                } else {
                    StepUpDecision(StepUpChallengeType.GOOGLE_REAUTH, "Admin Google re-authentication required before $action.")
                }
            }
        }
    }

    /**
     * Uniform authentication error wording that never discloses whether an account or email exists.
     */
    fun sanitizeAuthErrorMessage(rawError: String?): String {
        val raw = rawError?.trim().orEmpty()
        val lower = raw.lowercase(Locale.US)
        if (lower.isEmpty()) {
            return "Authentication failed. Please try signing in again."
        }
        if (lower.contains("cancel") || lower.contains("closed")) {
            return "Sign-in was cancelled. Tap Sign in with Google to continue."
        }
        if (lower.contains("network") || lower.contains("timeout") || lower.contains("unavailable")) {
            return "Network unavailable while verifying your session. Check connectivity and retry."
        }
        if (lower.contains("user-not-found") ||
            lower.contains("wrong-password") ||
            lower.contains("invalid-email") ||
            lower.contains("invalid-credential") ||
            lower.contains("email") && lower.contains("not found") ||
            lower.contains("no account") ||
            lower.contains("account-exists") ||
            lower.contains("user-disabled")
        ) {
            return "Authentication failed. Verify your account credentials and workspace access, or contact your administrator."
        }
        if (lower.contains("too-many-requests") || lower.contains("locked")) {
            return "Too many verification attempts. Please wait briefly before retrying."
        }
        return scrubSensitiveSecrets(raw).take(180)
    }

    fun scrubSensitiveSecrets(raw: String?): String {
        var out = raw.orEmpty()
        if (out.isEmpty()) return ""
        for (rx in SECRET_PATTERNS) {
            out = out.replace(rx, "[REDACTED]")
        }
        out = out.replace(BEARER_REGEX, "$1[REDACTED]")
        out = out.replace(HEADER_KEY_PARAM_REGEX) { mr -> "${mr.groupValues[1]}[REDACTED]" }
        out = out.replace(PASSWORD_PIN_REGEX) { mr -> "${mr.groupValues[1]}=[REDACTED]" }
        return out
    }

    private fun isPrivateOrLoopbackHost(hostLower: String): Boolean {
        if (hostLower == "localhost" || hostLower == "127.0.0.1" || hostLower == "::1" || hostLower == "0.0.0.0") {
            return true
        }
        if (hostLower.endsWith(".local")) return true
        val ipv4 = hostLower.split(".")
        if (ipv4.size == 4 && ipv4.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4[0].toInt()
            val b = ipv4[1].toInt()
            if (a == 10 || a == 127 || a == 0) return true
            if (a == 172 && b in 16..31) return true
            if (a == 192 && b == 168) return true
            if (a == 169 && b == 254) return true
        }
        return hostLower.startsWith("fc") || hostLower.startsWith("fd") || hostLower.startsWith("fe80:")
    }

    private fun isLinkLocalMetadataHost(hostLower: String): Boolean {
        if (hostLower in METADATA_HOSTS) return true
        if (hostLower.startsWith("169.254.")) return true
        if (hostLower.startsWith("fe80:")) return true
        return false
    }

    fun validateOutboundUrl(
        rawUrl: String?,
        allowLanBridge: Boolean = false,
        requireTrustedHost: Boolean = false,
        extraAllowedHosts: Set<String> = emptySet()
    ): OutboundUrlCheckResult {
        val raw = rawUrl?.trim().orEmpty()
        if (raw.isEmpty()) return OutboundUrlCheckResult(false, reason = "URL is empty.")
        if (raw.any { it.code < 32 || it == ' ' }) {
            return OutboundUrlCheckResult(false, reason = "URL contains whitespace or control characters.")
        }
        val uri = runCatching { URI(raw) }.getOrNull()
            ?: return OutboundUrlCheckResult(false, reason = "Malformed URL.")
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme == "file" || scheme == "javascript" || scheme == "data" || scheme == "vbscript") {
            return OutboundUrlCheckResult(false, reason = "Blocked unsafe URI scheme '$scheme'.")
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return OutboundUrlCheckResult(false, reason = "Embedded credentials in URL are not allowed.")
        }
        val host = uri.host?.trim()?.lowercase(Locale.US).orEmpty()
        if (host.isEmpty()) {
            return OutboundUrlCheckResult(false, reason = "URL host is missing.")
        }
        if (isLinkLocalMetadataHost(host)) {
            return OutboundUrlCheckResult(false, reason = "Blocked link-local or cloud metadata host ($host).")
        }
        val isPrivate = isPrivateOrLoopbackHost(host)
        if (scheme == "http") {
            if (!allowLanBridge || !isPrivate) {
                return OutboundUrlCheckResult(false, reason = "Plaintext HTTP is allowed only for explicit local LAN bridge targets.")
            }
            return OutboundUrlCheckResult(true, normalizedUrl = uri.toString())
        }
        if (scheme != "https") {
            return OutboundUrlCheckResult(false, reason = "Only HTTPS endpoints are permitted.")
        }
        if (isPrivate && !allowLanBridge) {
            return OutboundUrlCheckResult(false, reason = "Private/loopback hosts are blocked unless LAN bridge mode is enabled.")
        }
        if (requireTrustedHost) {
            val allowlist = DEFAULT_TRUSTED_OUTBOUND_HOSTS + extraAllowedHosts.map { it.trim().lowercase(Locale.US) }
            val matched = allowlist.any { allowed ->
                host == allowed || host.endsWith(".$allowed")
            }
            if (!matched) {
                return OutboundUrlCheckResult(false, reason = "Host '$host' is not on the outbound egress allowlist.")
            }
        }
        return OutboundUrlCheckResult(true, normalizedUrl = uri.toString())
    }

    fun validateUploadFile(
        fileName: String,
        mimeType: String?,
        bytes: ByteArray,
        allowedKinds: Set<UploadFileKind> = setOf(UploadFileKind.PDF, UploadFileKind.PNG, UploadFileKind.JPEG, UploadFileKind.WEBP),
        maxBytes: Long = 15L * 1024L * 1024L
    ): UploadValidationResult {
        val cleanName = fileName.trim()
        if (cleanName.isEmpty() || cleanName.contains("..") || cleanName.contains("/") || cleanName.contains("\\")) {
            return UploadValidationResult(false, reason = "Invalid upload filename.")
        }
        if (bytes.isEmpty()) {
            return UploadValidationResult(false, reason = "File is empty.")
        }
        if (bytes.size.toLong() > maxBytes) {
            return UploadValidationResult(false, reason = "File exceeds max allowed size (${maxBytes / (1024 * 1024)} MB).")
        }
        val ext = cleanName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        if (ext == "svg" || mime.contains("svg") || mime.contains("html") || mime.contains("javascript")) {
            return UploadValidationResult(false, reason = "Active HTML/SVG/script file uploads are blocked.")
        }

        val detected = detectMagicFileKind(bytes)
        if (detected == null || detected !in allowedKinds) {
            return UploadValidationResult(false, reason = "File signature does not match an allowed safe format ($allowedKinds).")
        }
        val extOk = when (detected) {
            UploadFileKind.PDF -> ext == "pdf" && (mime.isEmpty() || mime == "application/pdf")
            UploadFileKind.PNG -> ext == "png" && (mime.isEmpty() || mime == "image/png")
            UploadFileKind.JPEG -> (ext == "jpg" || ext == "jpeg") && (mime.isEmpty() || mime == "image/jpeg" || mime == "image/jpg")
            UploadFileKind.WEBP -> ext == "webp" && (mime.isEmpty() || mime == "image/webp")
            UploadFileKind.JSON -> (ext == "json" || ext == "gvpl") && (mime.isEmpty() || mime.contains("json") || mime == "text/plain")
        }
        if (!extOk) {
            return UploadValidationResult(false, detected, "File extension or MIME type mismatches detected $detected header.")
        }
        return UploadValidationResult(true, detected)
    }

    fun detectMagicFileKind(bytes: ByteArray): UploadFileKind? {
        if (bytes.size >= 5 &&
            bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[4] == '-'.code.toByte()
        ) {
            return UploadFileKind.PDF
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return UploadFileKind.PNG
        }
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return UploadFileKind.JPEG
        }
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return UploadFileKind.WEBP
        }
        val head = bytes.copyOfRange(0, minOf(bytes.size, 256)).toString(StandardCharsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if ((head.startsWith("{") || head.startsWith("[")) && !head.contains("<script", ignoreCase = true)) {
            return UploadFileKind.JSON
        }
        return null
    }

    fun signBridgeEnvelope(
        payloadJson: String,
        sharedSecret: String,
        timestampMs: Long = System.currentTimeMillis(),
        nonce: String = java.util.UUID.randomUUID().toString().replace("-", "")
    ): SignedBridgeEnvelope {
        val canonical = "$timestampMs.$nonce.$payloadJson"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(sharedSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        val sig = mac.doFinal(canonical.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return SignedBridgeEnvelope(timestampMs, nonce, sig, payloadJson)
    }

    fun escapeCsvCellSafe(raw: Any?): String {
        val s = (raw?.toString()?.replace("\r\n", " ")?.replace("\n", " ") ?: "").trim()
        val isNum = raw is Number || Regex("^-?\\d+(\\.\\d+)?$").matches(s)
        val safe = if (!isNum && s.isNotEmpty() && s[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) "'$s" else s
        return if (safe.contains(',') || safe.contains('"')) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }
}

class BridgeReplayGuard(
    private val windowMs: Long = 120_000L,
    private val maxTrackedNonces: Int = 1000,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val seenNonces = LinkedHashMap<String, Long>(64, 0.75f, true)

    fun verifyEnvelope(envelope: SignedBridgeEnvelope, sharedSecret: String): BridgeReplayResult {
        if (sharedSecret.isBlank()) {
            return BridgeReplayResult(false, "Bridge shared secret is not configured.")
        }
        val cleanNonce = envelope.nonce.trim()
        if (cleanNonce.length < 8 || cleanNonce.length > 128) {
            return BridgeReplayResult(false, "Invalid bridge nonce.")
        }
        val now = nowProvider()
        if (kotlin.math.abs(now - envelope.timestampMs) > windowMs) {
            return BridgeReplayResult(false, "Bridge request timestamp outside allowed ${windowMs / 1000}s window.")
        }
        val expected = EnterpriseSecurityGuards.signBridgeEnvelope(
            payloadJson = envelope.payloadJson,
            sharedSecret = sharedSecret,
            timestampMs = envelope.timestampMs,
            nonce = cleanNonce
        ).signatureHex
        val sigOk = MessageDigest.isEqual(
            expected.lowercase(Locale.US).toByteArray(StandardCharsets.UTF_8),
            envelope.signatureHex.trim().lowercase(Locale.US).toByteArray(StandardCharsets.UTF_8)
        )
        if (!sigOk) {
            return BridgeReplayResult(false, "Invalid bridge HMAC signature.")
        }
        synchronized(lock) {
            val it = seenNonces.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (now - entry.value > windowMs * 2L) it.remove()
            }
            if (seenNonces.containsKey(cleanNonce)) {
                return BridgeReplayResult(false, "Replayed bridge nonce rejected.")
            }
            seenNonces[cleanNonce] = now
            while (seenNonces.size > maxTrackedNonces) {
                val eldest = seenNonces.entries.iterator()
                if (eldest.hasNext()) {
                    eldest.next()
                    eldest.remove()
                } else break
            }
        }
        return BridgeReplayResult(true)
    }
}
