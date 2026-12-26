package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.Color
import com.google.firebase.Timestamp
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class ItemMasterSection(
    val key: String,
    val label: String,
    val addLabel: String,
    val isConfigMaster: Boolean,
    val subtitle: String
) {
    ITEM_CATEGORY("ITEM_CATEGORY", "Item Category", "Add Category", true, "Category tree, final flags, returnable status & dimensional inspection"),
    FINISH_GOODS("FINISH_GOODS", "Products", "Add Finish Goods", false, "Existing products & new enquiries with group, customer, grade & thumbnails"),
    VALVE_BOM("VALVE_BOM", "Valve BOM & Drawings", "Add BOM", false, "Structured multi-level valve BOMs, drawing revisions & 1-tap PRC RM auto-issue"),
    PRODUCT_GROUP("PRODUCT_GROUP", "Product Group", "Add Product Group", false, "Reusable valve kit groups & live multi-item BOM builder"),
    RAW_MATERIAL("RAW_MATERIAL", "Raw Material", "Add Raw Material", false, "ASTM forged bars, billets, castings, weight & HSN/GST"),
    CONSUMABLE("CONSUMABLE", "Consumable", "Add Consumable", false, "Valve trim parts, bolts, gaskets, stems & seat rings"),
    SEMI_FINISH("SEMI_FINISH", "Semi Finish", "Add Semi Finish", false, "Machined bodies, bonnets, plugs & WIP valve sub-assemblies"),
    PACKING_MATERIAL("PACKING_MATERIAL", "Packing Material", "Add Packing", false, "Export crates, corrugated boxes, pallets & packaging materials"),
    MACHINE("MACHINE", "Machine Master", "Add Machine", true, "CNC, VMC, testing benches, preventive maintenance & process mapping"),
    GAUGE("GAUGE", "Gauge & Instruments", "Add Gauge", true, "Calibrated micrometers, pressure gauges, thread rings & inspection tools"),
    MATERIAL_GRADE("MATERIAL_GRADE", "Material Grade", "Add Grade", true, "ASTM material grades, scrap group mapping & shopfloor colour codes"),
    SCRAP_GROUP("SCRAP_GROUP", "Scrap Group", "Add Scrap Group", true, "Scrap & waste classifications with accounting units");

    companion object {
        fun fromKey(key: String): ItemMasterSection =
            entries.firstOrNull { it.key == key } ?: FINISH_GOODS
    }
}

data class BomLine(
    val itemName: String,
    val qty: Double
)

object BomSerializer {
    fun parse(raw: String): List<BomLine> {
        if (raw.isBlank()) return emptyList()
        return raw.lines()
            .map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    !it.startsWith(GvplValveEngineeringCatalog.ENG_META_PREFIX) &&
                    !it.startsWith("@POL::")
            }
            .mapNotNull { line ->
                val parts = line.split("::").map { it.trim() }
                if (parts.size >= 2) {
                    val name = parts[0]
                    val qty = parts[1].toDoubleOrNull() ?: 1.0
                    if (name.isNotBlank()) BomLine(name, qty) else null
                } else {
                    BomLine(line, 1.0)
                }
            }
    }

    fun serialize(lines: List<BomLine>): String =
        lines
            .filter { it.itemName.isNotBlank() && it.qty > 0.0 }
            .joinToString("\n") { line ->
                val cleanName = line.itemName.replace("::", "-").trim()
                val qtyStr = if (line.qty % 1.0 == 0.0) line.qty.toLong().toString() else line.qty.toString()
                "$cleanName :: $qtyStr"
            }
            .take(7800)

    fun parseGroups(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val seen = linkedSetOf<String>()
        val result = mutableListOf<String>()
        raw.split('\r', '\n', '|', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { part ->
                val key = part.lowercase()
                if (seen.add(key)) result.add(part)
            }
        return result
    }

    fun serializeGroups(groups: List<String>): String {
        val seen = linkedSetOf<String>()
        val result = mutableListOf<String>()
        groups.map { it.replace("|", "/").trim() }
            .filter { it.isNotEmpty() }
            .forEach { part ->
                val key = part.lowercase()
                if (seen.add(key)) result.add(part)
            }
        return result.joinToString(" | ").take(950)
    }
}

object ImageThumbHelper {
    private const val MAX_DIMENSION = 240
    private const val MAX_DATA_URL_CHARS = 68_000

    /**
     * Auto-compresses a picked image URI into a lightweight JPEG Base64 data URL (<= 68 KB)
     * so it syncs cleanly across Android, Windows Desktop, and Web via Firestore.
     */
    fun compressUriToDataUrl(context: Context, uri: Uri): Result<String> = runCatching {
        val resolver = context.contentResolver
        // First pass: bounds only to avoid OOM on high-megapixel phone photos
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            ?: error("Unable to open selected image.")

        val srcW = boundsOpts.outWidth.coerceAtLeast(1)
        val srcH = boundsOpts.outHeight.coerceAtLeast(1)
        var sample = 1
        while (srcW / (sample * 2) >= MAX_DIMENSION && srcH / (sample * 2) >= MAX_DIMENSION) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: error("Could not decode image.")

        val longest = max(decoded.width, decoded.height)
        val scaled = if (longest > MAX_DIMENSION) {
            val ratio = MAX_DIMENSION.toFloat() / longest.toFloat()
            val targetW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        var quality = 80
        var dataUrl = ""
        try {
            while (quality >= 25) {
                out.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                dataUrl = "data:image/jpeg;base64,$b64"
                if (dataUrl.length <= MAX_DATA_URL_CHARS) break
                quality -= 12
            }
        } finally {
            scaled.recycle()
        }
        if (dataUrl.length > 84_000) {
            error("Compressed image is still too large. Please pick a simpler image.")
        }
        dataUrl
    }

    fun decodeDataUrlToBitmap(dataUrl: String): Bitmap? {
        if (dataUrl.isBlank()) return null
        return runCatching {
            val base64Part = dataUrl.substringAfter(",", dataUrl)
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
}

object GvplItemCatalog {
    val defaultUnits = listOf("NOS", "KGS", "KG", "SET", "MTR", "BOX", "LTR", "PCS", "PKT", "PAIR", "TON")
    val mfgStatuses = listOf("Regular", "Made to Order", "Prototype", "Discontinued")
    val packingTypes = listOf("No", "Box", "Wooden Crate", "Pallet", "Poly Bag", "Carton", "Loose", "Bundle")
    val colourCodeOptions = listOf("", "GREEN", "RED", "BLUE", "YELLOW", "WHITE", "ORANGE", "BLACK", "SILVER", "BROWN")
    val rootCategoryNames = listOf(
        "Finish Goods",
        "Consumable",
        "Raw Material",
        "Semi Finish",
        "Machineries",
        "Gauges & Instruments",
        "Packing Material"
    )
    val gstRateOptions = listOf(
        "0" to "NILL (0%)",
        "5" to "5 %",
        "12" to "12 %",
        "18" to "18 %",
        "28" to "28 %"
    )

    fun uomDisplayLabel(code: String): String = when (code.trim().uppercase()) {
        "NOS" -> "[NOS] Numbers"
        "KGS", "KG" -> "[KGS] Kilograms"
        "SET" -> "[SET] Sets"
        "MTR" -> "[MTR] Meters"
        "BOX" -> "[BOX] Boxes"
        "LTR" -> "[LTR] Liters"
        "PCS" -> "[PCS] Pieces"
        "PKT" -> "[PKT] Packets"
        "PAIR" -> "[PAIR] Pairs"
        "TON" -> "[TON] Metric Tons"
        else -> code.trim().uppercase().let { if (it.isBlank()) "" else "[$it] $it" }
    }

    fun formatGstLabel(raw: String): String {
        val num = raw.trim().toDoubleOrNull() ?: 0.0
        val clean = if (num == num.toLong().toDouble()) num.toLong().toString() else num.toString()
        return gstRateOptions.firstOrNull { it.first == clean }?.second ?: "$clean %"
    }

    fun formatBomQty(qty: Double): String = String.format(Locale.US, "%.3f", qty)

    fun formatTimestamp(ts: Timestamp?): String {
        if (ts == null) return "-"
        val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US)
        return fmt.format(ts.toDate())
    }

    fun colorForGradeCode(code: String): Color? = when (code.trim().uppercase()) {
        "GREEN" -> Color(0xFF15803D)
        "RED" -> Color(0xFFDC2626)
        "BLUE" -> Color(0xFF2563EB)
        "YELLOW" -> Color(0xFFCA8A04)
        "ORANGE" -> Color(0xFFEA580C)
        "BLACK" -> Color(0xFF1E293B)
        "SILVER", "GREY", "GRAY" -> Color(0xFF64748B)
        "BROWN" -> Color(0xFF92400E)
        "WHITE" -> Color(0xFFCBD5E1)
        else -> null
    }

    private fun cfg(
        masterType: String,
        code: String,
        name: String,
        parentGroup: String = "",
        flagA: Boolean = false,
        flagB: Boolean = false,
        effectIn: String = "",
        colorCode: String = "",
        symbol: String = ""
    ): ConfigMasterRecord = ConfigMasterRecord(
        masterType = masterType,
        code = code,
        name = name,
        parentGroup = parentGroup,
        flagA = flagA,
        flagB = flagB,
        effectIn = effectIn,
        colorCode = colorCode,
        symbol = symbol,
        status = "ACTIVE"
    )

    /**
     * Exact parity with desktop-web/src/data/gvplCatalogs.ts authenticItemMasterDefaults()
     */
    fun authenticItemMasterDefaults(): List<Pair<String, ConfigMasterRecord>> = listOf(
        // 7 Root Item Categories
        "itm_cat_fg" to cfg("ITEM_CATEGORY", "FG", "Finish Goods", parentGroup = "NA", effectIn = "No"),
        "itm_cat_con" to cfg("ITEM_CATEGORY", "CON", "Consumable", parentGroup = "NA", effectIn = "No"),
        "itm_cat_rm" to cfg("ITEM_CATEGORY", "RM", "Raw Material", parentGroup = "NA", effectIn = "No"),
        "itm_cat_sf" to cfg("ITEM_CATEGORY", "SF", "Semi Finish", parentGroup = "NA", effectIn = "No"),
        "itm_cat_mch" to cfg("ITEM_CATEGORY", "MCH", "Machineries", parentGroup = "NA", effectIn = "No"),
        "itm_cat_gau" to cfg("ITEM_CATEGORY", "GAU", "Gauges & Instruments", parentGroup = "NA", effectIn = "No"),
        "itm_cat_pkg" to cfg("ITEM_CATEGORY", "PKG", "Packing Material", parentGroup = "NA", effectIn = "No"),
        // Industrial Valve & Engineering Sub-Categories (Complete GVPL Catalog)
        "itm_cat_gv" to cfg("ITEM_CATEGORY", "GV", "GATE VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_kngv" to cfg("ITEM_CATEGORY", "KNGV", "KNIFE GATE VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_glv" to cfg("ITEM_CATEGORY", "GLV", "GLOBE VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_yglv" to cfg("ITEM_CATEGORY", "YGLV", "Y-GLOBE VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_ndlv" to cfg("ITEM_CATEGORY", "NDLV", "NEEDLE VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_bv" to cfg("ITEM_CATEGORY", "BV", "BALL VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_lcv" to cfg("ITEM_CATEGORY", "LCV", "LIFT CHECK VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_swcv" to cfg("ITEM_CATEGORY", "SWCV", "SWING CHECK VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_wfcv" to cfg("ITEM_CATEGORY", "WFCV", "WAFER CHECK VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_btfy" to cfg("ITEM_CATEGORY", "BTFY", "BUTTERFLY VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_sttp" to cfg("ITEM_CATEGORY", "STTP", "STEAM TRAP", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_ystr" to cfg("ITEM_CATEGORY", "YSTR", "Y-STRAINER", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_bsst" to cfg("ITEM_CATEGORY", "BSST", "BASKET STRAINER", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_sprv" to cfg("ITEM_CATEGORY", "SPRV", "SAFETY RELIEF VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_dphm" to cfg("ITEM_CATEGORY", "DPHM", "DIAPHRAGM VALVE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_igls" to cfg("ITEM_CATEGORY", "IGLS", "SIGHT GLASS", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_tspr" to cfg("ITEM_CATEGORY", "TSPR", "TEST & SPARE", parentGroup = "Finish Goods", flagA = true, effectIn = "Yes"),
        "itm_cat_rb" to cfg("ITEM_CATEGORY", "RB", "ROUND BAR", parentGroup = "Raw Material", effectIn = "Yes"),
        "itm_cat_sb" to cfg("ITEM_CATEGORY", "SB", "SQUARE BAR", parentGroup = "Raw Material", effectIn = "Yes"),
        "itm_cat_frg" to cfg("ITEM_CATEGORY", "FRG", "RAW FORGING / CASTING", parentGroup = "Raw Material", effectIn = "Yes"),
        "itm_cat_bhk" to cfg("ITEM_CATEGORY", "BHK", "SCRAP / BHUKKI BY-PRODUCT", parentGroup = "Raw Material", effectIn = "No"),
        "itm_cat_bdy" to cfg("ITEM_CATEGORY", "BDY", "BODY", parentGroup = "Semi Finish", effectIn = "Yes"),
        "itm_cat_bnt" to cfg("ITEM_CATEGORY", "BNT", "BONNET", parentGroup = "Semi Finish", effectIn = "Yes"),
        "itm_cat_plg" to cfg("ITEM_CATEGORY", "PLG", "PLUG", parentGroup = "Semi Finish", effectIn = "Yes"),
        "itm_cat_stm" to cfg("ITEM_CATEGORY", "STM", "GLOBE STEM", parentGroup = "Consumable", effectIn = "Yes"),
        "itm_cat_srg" to cfg("ITEM_CATEGORY", "SRG", "GLOBE SEAT RING", parentGroup = "Consumable", effectIn = "Yes"),
        "itm_cat_gsk" to cfg("ITEM_CATEGORY", "GSK", "GASKET", parentGroup = "Consumable", effectIn = "No"),
        "itm_cat_hbt" to cfg("ITEM_CATEGORY", "HBT", "HEX BOLT", parentGroup = "Consumable", effectIn = "No"),
        "itm_cat_ebt" to cfg("ITEM_CATEGORY", "EBT", "EYE BOLT", parentGroup = "Consumable", effectIn = "No"),
        "itm_cat_gbs" to cfg("ITEM_CATEGORY", "GBS", "GLAND BUSH", parentGroup = "Consumable", effectIn = "No"),
        "itm_cat_gfl" to cfg("ITEM_CATEGORY", "GFL", "GLAND FLANGED", parentGroup = "Consumable", effectIn = "No"),
        "itm_cat_bto" to cfg("ITEM_CATEGORY", "BTO", "BOUGHT-OUT FASTENERS & SEALS", parentGroup = "Consumable", effectIn = "No"),
        "itm_cat_box" to cfg("ITEM_CATEGORY", "BOX", "Box", parentGroup = "Packing Material", effectIn = "No"),
        // Scrap Groups (including Bhukki / Turning Chips)
        "itm_scr_01" to cfg("SCRAP_GROUP", "SCR-01", "Scrap & Waste", symbol = "NOS"),
        "itm_scr_02" to cfg("SCRAP_GROUP", "SCR-02", "SS Turning / Cutting Bhukki Scrap", symbol = "KGS"),
        "itm_scr_03" to cfg("SCRAP_GROUP", "SCR-03", "CS / MS Forging & Bar Cutting Scrap", symbol = "KGS"),
        // 17 ASTM Material Grades
        "itm_grd_a105" to cfg("MATERIAL_GRADE", "A105", "ASTM A 105", parentGroup = "Scrap & Waste"),
        "itm_grd_f304l" to cfg("MATERIAL_GRADE", "F304L", "ASTM A 182 Gr. F-304/L", parentGroup = "Scrap & Waste", colorCode = "GREEN"),
        "itm_grd_f316l" to cfg("MATERIAL_GRADE", "F316L", "ASTM A 182 Gr. F-316/L", parentGroup = "Scrap & Waste", colorCode = "RED"),
        "itm_grd_b7" to cfg("MATERIAL_GRADE", "B7", "ASTM A 193 Gr. B7", parentGroup = "Scrap & Waste"),
        "itm_grd_b8" to cfg("MATERIAL_GRADE", "B8", "ASTM A 193 Gr. B8", parentGroup = "Scrap & Waste"),
        "itm_grd_8m" to cfg("MATERIAL_GRADE", "8M", "ASTM A 194 GR. 8M", parentGroup = "Scrap & Waste"),
        "itm_grd_ca15" to cfg("MATERIAL_GRADE", "CA15", "ASTM A 217 GR. CA-15", parentGroup = "Scrap & Waste"),
        "itm_grd_cf8m" to cfg("MATERIAL_GRADE", "CF8M", "ASTM A 351 GR. CF8M", parentGroup = "Scrap & Waste"),
        "itm_grd_wcb" to cfg("MATERIAL_GRADE", "WCB", "ASTM A 216 GR. WCB", parentGroup = "Scrap & Waste"),
        "itm_grd_ss304" to cfg("MATERIAL_GRADE", "SS304", "ASTM A 479 TYPE SS304", parentGroup = "Scrap & Waste"),
        "itm_grd_ss410" to cfg("MATERIAL_GRADE", "SS410", "ASTM A 479 TYPE SS410", parentGroup = "Scrap & Waste"),
        "itm_grd_incw" to cfg("MATERIAL_GRADE", "INCW", "BRAIDED RING WITH INCONEL WIRE", parentGroup = "Scrap & Waste"),
        "itm_grd_cs" to cfg("MATERIAL_GRADE", "CS", "CARBON STEEL", parentGroup = "Scrap & Waste"),
        "itm_grd_cszp" to cfg("MATERIAL_GRADE", "CSZP", "CARBON STEEL WITH ZINK PLATED", parentGroup = "Scrap & Waste"),
        "itm_grd_en1a" to cfg("MATERIAL_GRADE", "EN1A", "EN1A", parentGroup = "Scrap & Waste"),
        "itm_grd_grfl" to cfg("MATERIAL_GRADE", "GRFL", "GRAFOIL", parentGroup = "Scrap & Waste"),
        "itm_grd_ms" to cfg("MATERIAL_GRADE", "MS", "MS", parentGroup = "Scrap & Waste")
    )
}
