package com.example.services

import android.content.Context
import com.example.data.GvplAccountCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GstOnlineLookupResult(
    val valid: Boolean,
    val onlineMatched: Boolean = false,
    val normalizedGstin: String = "",
    val legalName: String = "",
    val tradeName: String = "",
    val address: String = "",
    val city: String = "",
    val district: String = "",
    val state: String = "",
    val stateCode: String = "",
    val pincode: String = "",
    val pan: String = "",
    val gstStatus: String = "",
    val entityType: String = "",
    val taxRegime: String = "",
    val sourceLabel: String = "",
    val message: String = ""
)

object GstLookupService {
    private const val PREFS_NAME = "gvpl_gst_lookup_prefs"
    private const val KEY_GST_API_KEY = "gst_api_key"

    fun getSavedApiKey(context: Context): String {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_GST_API_KEY, "")
            .orEmpty()
            .trim()
        return com.example.data.SecureSecretCipher.decryptSecret(context, raw)
    }

    fun saveApiKey(context: Context, apiKey: String) {
        val sealed = com.example.data.SecureSecretCipher.encryptSecret(context, apiKey.trim())
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GST_API_KEY, sealed)
            .apply()
    }

    private fun decodePanEntityType(pan: String): String {
        if (pan.length < 4) return ""
        return when (pan[3].uppercaseChar()) {
            'C' -> "Company (Pvt Ltd / Ltd)"
            'P' -> "Proprietorship / Individual"
            'F' -> "Partnership / LLP"
            'H' -> "HUF"
            'T' -> "Trust"
            'A' -> "AOP"
            'B' -> "BOI"
            'G' -> "Government"
            'L' -> "Local Authority"
            else -> "Registered Taxpayer"
        }
    }

    suspend fun lookupGstin(context: Context, rawGstin: String, companyStateCode: String = "24"): GstOnlineLookupResult =
        withContext(Dispatchers.IO) {
            val local = GvplAccountCatalog.verifyIndianGstin(rawGstin)
            if (!local.valid) {
                return@withContext GstOnlineLookupResult(
                    valid = false,
                    normalizedGstin = local.normalizedGstin,
                    message = local.message
                )
            }

            val gstin = local.normalizedGstin
            val entityType = decodePanEntityType(local.extractedPan)
            val taxRegime = if (local.stateCode == companyStateCode) {
                "Intra-State (CGST + SGST)"
            } else {
                "Inter-State (IGST)"
            }

            val apiKey = getSavedApiKey(context)
            val endpoints = buildList {
                if (apiKey.isNotBlank()) {
                    add("Custom GST API" to "https://sheet.gstincheck.co.in/check/$apiKey/$gstin")
                }
                add("Public GST Lookup" to "https://commonapi.mastersindia.co/commonapis/searchgstin?gstin=$gstin")
            }

            for ((sourceName, urlStr) in endpoints) {
                val urlCheck = com.example.data.EnterpriseSecurityGuards.validateOutboundUrl(
                    rawUrl = urlStr,
                    allowLanBridge = false,
                    requireTrustedHost = true,
                    extraAllowedHosts = setOf("commonapi.mastersindia.co")
                )
                if (!urlCheck.allowed) {
                    continue
                }
                val circuitKey = "gst_lookup_$sourceName"
                if (com.example.data.NetworkResilience.circuitBreaker.getState(circuitKey) == com.example.data.CircuitState.OPEN) {
                    continue
                }
                val fetched = try {
                    val json = fetchJson(urlCheck.normalizedUrl)
                    com.example.data.NetworkResilience.circuitBreaker.recordSuccess(circuitKey)
                    json
                } catch (e: Exception) {
                    com.example.data.NetworkResilience.circuitBreaker.recordFailure(circuitKey, e.localizedMessage ?: "GST portal error")
                    null
                } ?: continue
                val parsed = parseTaxpayerJson(fetched, gstin, local.extractedPan, local.stateCode, local.stateName, entityType, taxRegime, sourceName)
                if (parsed != null) return@withContext parsed
            }

            // Graceful fallback: instant GSTIN decoder succeeded even if public GST portal throttles/blocks
            GstOnlineLookupResult(
                valid = true,
                onlineMatched = false,
                normalizedGstin = gstin,
                state = local.stateName,
                stateCode = local.stateCode,
                pan = local.extractedPan,
                gstStatus = "Format Verified",
                entityType = entityType,
                taxRegime = taxRegime,
                sourceLabel = "Instant GSTIN Decoder",
                message = "GSTIN verified ($gstin) | ${local.stateCode} - ${local.stateName} | PAN ${local.extractedPan} | $taxRegime. Live portal unreachable — State & PAN auto-filled; enter Legal Name/Address manually or add a GST API Key."
            )
        }

    private fun fetchJson(urlStr: String): JSONObject? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6500
            readTimeout = 6500
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "GVPL-Nexus-ERP/2.6")
        }
        return try {
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                if (body.trim().startsWith("{")) JSONObject(body) else null
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseTaxpayerJson(
        root: JSONObject,
        gstin: String,
        pan: String,
        stateCode: String,
        fallbackState: String,
        entityType: String,
        taxRegime: String,
        sourceName: String
    ): GstOnlineLookupResult? {
        val dataObj = root.optJSONObject("data") ?: root
        val lgnm = dataObj.optString("lgnm").trim()
        val tradeNam = dataObj.optString("tradeNam").trim()
        val bestName = tradeNam.ifBlank { lgnm }
        if (bestName.isBlank()) return null

        val sts = dataObj.optString("sts").trim().ifBlank { "Active" }
        val pradr = dataObj.optJSONObject("pradr")
        val addrObj = pradr?.optJSONObject("addr")
        val formattedAdr = pradr?.optString("adr").orEmpty().trim()

        val bno = addrObj?.optString("bno").orEmpty().trim()
        val flno = addrObj?.optString("flno").orEmpty().trim()
        val bnm = addrObj?.optString("bnm").orEmpty().trim()
        val st = addrObj?.optString("st").orEmpty().trim()
        val loc = addrObj?.optString("loc").orEmpty().trim()
        val dst = addrObj?.optString("dst").orEmpty().trim()
        val stcd = addrObj?.optString("stcd").orEmpty().trim().ifBlank { fallbackState }
        val pncd = addrObj?.optString("pncd").orEmpty().trim()

        val builtAddress = formattedAdr.ifBlank {
            listOf(bno, flno, bnm, st, loc, dst, stcd, pncd)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
        }
        val city = dst.ifBlank { loc }

        return GstOnlineLookupResult(
            valid = true,
            onlineMatched = true,
            normalizedGstin = gstin,
            legalName = lgnm,
            tradeName = tradeNam,
            address = builtAddress,
            city = city,
            district = dst,
            state = stcd,
            stateCode = stateCode,
            pincode = pncd,
            pan = pan,
            gstStatus = sts,
            entityType = entityType,
            taxRegime = taxRegime,
            sourceLabel = sourceName,
            message = "$sourceName matched: $bestName | Status: $sts | $stcd ($stateCode) | $taxRegime"
        )
    }
}
