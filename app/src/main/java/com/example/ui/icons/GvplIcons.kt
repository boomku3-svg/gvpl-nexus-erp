package com.example.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom 1.5px geometric-stroke vector icon suite for GVPL Nexus ERP.
 * Zero Unicode emojis; crisp industrial engineering CAD aesthetic.
 */
object GvplIcons {
    private val strokeBrush = SolidColor(Color.Black)

    private fun geometricIcon(
        name: String,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = strokeBrush,
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }.build()

    val Dashboard: ImageVector by lazy {
        geometricIcon("Dashboard") {
            moveTo(3f, 3f); lineTo(10f, 3f); lineTo(10f, 10f); lineTo(3f, 10f); close()
            moveTo(14f, 3f); lineTo(21f, 3f); lineTo(21f, 8f); lineTo(14f, 8f); close()
            moveTo(14f, 12f); lineTo(21f, 12f); lineTo(21f, 21f); lineTo(14f, 21f); close()
            moveTo(3f, 14f); lineTo(10f, 14f); lineTo(10f, 21f); lineTo(3f, 21f); close()
        }
    }

    val Configuration: ImageVector by lazy {
        geometricIcon("Configuration") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(4f, 18f); lineTo(20f, 18f)
            moveTo(8f, 4f); lineTo(8f, 8f)
            moveTo(16f, 10f); lineTo(16f, 14f)
            moveTo(10f, 16f); lineTo(10f, 20f)
        }
    }

    val Accounts: ImageVector by lazy {
        geometricIcon("Accounts") {
            moveTo(4f, 4f); lineTo(14f, 4f); lineTo(14f, 20f); lineTo(4f, 20f); close()
            moveTo(14f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); lineTo(14f, 20f)
            moveTo(7f, 8f); lineTo(11f, 8f)
            moveTo(7f, 12f); lineTo(11f, 12f)
            moveTo(7f, 16f); lineTo(11f, 16f)
            moveTo(17f, 13f); lineTo(17f, 16f)
        }
    }

    val ItemMaster: ImageVector by lazy {
        geometricIcon("ItemMaster") {
            moveTo(12f, 3f); lineTo(20f, 7.5f); lineTo(20f, 16.5f); lineTo(12f, 21f); lineTo(4f, 16.5f); lineTo(4f, 7.5f); close()
            moveTo(4f, 7.5f); lineTo(12f, 12f); lineTo(20f, 7.5f)
            moveTo(12f, 12f); lineTo(12f, 21f)
        }
    }

    val UserMaster: ImageVector by lazy {
        geometricIcon("UserMaster") {
            moveTo(12f, 4f); arcToRelative(3.5f, 3.5f, 0f, true, true, 0f, 7f)
            arcToRelative(3.5f, 3.5f, 0f, true, true, 0f, -7f)
            moveTo(4.5f, 20f); curveTo(4.5f, 16f, 7.8f, 14f, 12f, 14f)
            curveTo(16.2f, 14f, 19.5f, 16f, 19.5f, 20f)
            moveTo(18f, 5f); lineTo(21f, 5f); moveTo(19.5f, 3.5f); lineTo(19.5f, 6.5f)
        }
    }

    val Purchase: ImageVector by lazy {
        geometricIcon("Purchase") {
            moveTo(5f, 3f); lineTo(16f, 3f); lineTo(19f, 6f); lineTo(19f, 21f); lineTo(5f, 21f); close()
            moveTo(15f, 3f); lineTo(15f, 7f); lineTo(19f, 7f)
            moveTo(8f, 11f); lineTo(16f, 11f)
            moveTo(8f, 15f); lineTo(14f, 15f)
            moveTo(8f, 18f); lineTo(12f, 18f)
        }
    }

    val Store: ImageVector by lazy {
        geometricIcon("Store") {
            moveTo(3f, 9f); lineTo(12f, 4f); lineTo(21f, 9f); lineTo(21f, 20f); lineTo(3f, 20f); close()
            moveTo(7f, 20f); lineTo(7f, 13f); lineTo(17f, 13f); lineTo(17f, 20f)
            moveTo(7f, 16.5f); lineTo(17f, 16.5f)
        }
    }

    val Production: ImageVector by lazy {
        geometricIcon("Production") {
            moveTo(3f, 20f); lineTo(3f, 9f); lineTo(9f, 13f); lineTo(9f, 9f); lineTo(15f, 13f); lineTo(15f, 6f); lineTo(21f, 6f); lineTo(21f, 20f); close()
            moveTo(7f, 16.5f); lineTo(9f, 16.5f)
            moveTo(13f, 16.5f); lineTo(15f, 16.5f)
            moveTo(18f, 11f); lineTo(18f, 16.5f)
        }
    }

    val ValveProcess: ImageVector by lazy {
        geometricIcon("ValveProcess") {
            moveTo(3f, 10f); lineTo(3f, 18f)
            moveTo(21f, 10f); lineTo(21f, 18f)
            moveTo(3f, 11f); lineTo(12f, 14f); lineTo(21f, 11f)
            moveTo(3f, 17f); lineTo(12f, 14f); lineTo(21f, 17f)
            moveTo(12f, 14f); lineTo(12f, 6f)
            moveTo(7f, 6f); lineTo(17f, 6f)
        }
    }

    val Outsource: ImageVector by lazy {
        geometricIcon("Outsource") {
            moveTo(3f, 7f); lineTo(15f, 7f); lineTo(15f, 17f); lineTo(3f, 17f); close()
            moveTo(15f, 10f); lineTo(19f, 10f); lineTo(21f, 13f); lineTo(21f, 17f); lineTo(15f, 17f)
            moveTo(7f, 19f); arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, -3f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, 3f)
            moveTo(17.5f, 19f); arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, -3f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, 3f)
        }
    }

    val QualityNdt: ImageVector by lazy {
        geometricIcon("QualityNdt") {
            moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 12f)
            curveTo(19.5f, 16.5f, 16.2f, 19.6f, 12f, 21f)
            curveTo(7.8f, 19.6f, 4.5f, 16.5f, 4.5f, 12f); lineTo(4.5f, 6f); close()
            moveTo(8.5f, 12f); lineTo(11f, 14.5f); lineTo(15.8f, 9.5f)
        }
    }

    val PressureGauge: ImageVector by lazy {
        geometricIcon("PressureGauge") {
            moveTo(12f, 4f); arcToRelative(8f, 8f, 0f, true, true, 0f, 16f)
            arcToRelative(8f, 8f, 0f, true, true, 0f, -16f)
            moveTo(12f, 12f); lineTo(16f, 8.5f)
            moveTo(11f, 12f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
            moveTo(8f, 16f); lineTo(16f, 16f)
        }
    }

    val PackingDispatch: ImageVector by lazy {
        geometricIcon("PackingDispatch") {
            moveTo(4f, 8f); lineTo(20f, 8f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(4f, 8f); lineTo(7f, 4f); lineTo(17f, 4f); lineTo(20f, 8f)
            moveTo(12f, 4f); lineTo(12f, 12f)
            moveTo(9f, 15f); lineTo(15f, 15f)
        }
    }

    val QrScan: ImageVector by lazy {
        geometricIcon("QrScan") {
            moveTo(4f, 8f); lineTo(4f, 4f); lineTo(8f, 4f)
            moveTo(16f, 4f); lineTo(20f, 4f); lineTo(20f, 8f)
            moveTo(20f, 16f); lineTo(20f, 20f); lineTo(16f, 20f)
            moveTo(8f, 20f); lineTo(4f, 20f); lineTo(4f, 16f)
            moveTo(7f, 12f); lineTo(17f, 12f)
            moveTo(8f, 8f); lineTo(10f, 8f); lineTo(10f, 10f); lineTo(8f, 10f); close()
            moveTo(14f, 14f); lineTo(16f, 14f); lineTo(16f, 16f); lineTo(14f, 16f); close()
        }
    }

    val PrintDoc: ImageVector by lazy {
        geometricIcon("PrintDoc") {
            moveTo(7f, 8f); lineTo(7f, 4f); lineTo(17f, 4f); lineTo(17f, 8f)
            moveTo(5f, 8f); lineTo(19f, 8f); lineTo(19f, 16f); lineTo(17f, 16f)
            moveTo(7f, 16f); lineTo(5f, 16f); lineTo(5f, 8f)
            moveTo(7f, 13f); lineTo(17f, 13f); lineTo(17f, 20f); lineTo(7f, 20f); close()
            moveTo(10f, 16.5f); lineTo(14f, 16.5f)
        }
    }

    val ExportCsv: ImageVector by lazy {
        geometricIcon("ExportCsv") {
            moveTo(12f, 4f); lineTo(12f, 15f)
            moveTo(8f, 11f); lineTo(12f, 15f); lineTo(16f, 11f)
            moveTo(4f, 16f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 16f)
        }
    }

    val AiAssistant: ImageVector by lazy {
        geometricIcon("AiAssistant") {
            moveTo(12f, 3f); lineTo(14.2f, 9.8f); lineTo(21f, 12f); lineTo(14.2f, 14.2f)
            lineTo(12f, 21f); lineTo(9.8f, 14.2f); lineTo(3f, 12f); lineTo(9.8f, 9.8f); close()
            moveTo(18f, 4f); lineTo(18f, 7f)
            moveTo(16.5f, 5.5f); lineTo(19.5f, 5.5f)
        }
    }

    val MenuDrawer: ImageVector by lazy {
        geometricIcon("MenuDrawer") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(4f, 18f); lineTo(16f, 18f)
        }
    }

    val Search: ImageVector by lazy {
        geometricIcon("Search") {
            moveTo(10.5f, 4f); arcToRelative(6.5f, 6.5f, 0f, true, true, 0f, 13f)
            arcToRelative(6.5f, 6.5f, 0f, true, true, 0f, -13f)
            moveTo(15.5f, 15.5f); lineTo(20f, 20f)
        }
    }

    val Plus: ImageVector by lazy {
        geometricIcon("Plus") {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    val Check: ImageVector by lazy {
        geometricIcon("Check") {
            moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19.5f, 7.5f)
        }
    }

    val AlertTriangle: ImageVector by lazy {
        geometricIcon("AlertTriangle") {
            moveTo(12f, 3.5f); lineTo(21f, 19.5f); lineTo(3f, 19.5f); close()
            moveTo(12f, 9.5f); lineTo(12f, 14f)
            moveTo(12f, 16.8f); lineTo(12f, 17.2f)
        }
    }

    val ClockPending: ImageVector by lazy {
        geometricIcon("ClockPending") {
            moveTo(12f, 4f); arcToRelative(8f, 8f, 0f, true, true, 0f, 16f)
            arcToRelative(8f, 8f, 0f, true, true, 0f, -16f)
            moveTo(12f, 8f); lineTo(12f, 12.5f); lineTo(15.5f, 14.5f)
        }
    }

    val RefreshSync: ImageVector by lazy {
        geometricIcon("RefreshSync") {
            moveTo(20f, 12f); arcToRelative(8f, 8f, 0f, true, true, -2.3f, -5.7f)
            moveTo(20f, 4f); lineTo(20f, 9f); lineTo(15f, 9f)
        }
    }

    val KeyLock: ImageVector by lazy {
        geometricIcon("KeyLock") {
            moveTo(8f, 10f); arcToRelative(4f, 4f, 0f, true, true, 0f, 8f)
            arcToRelative(4f, 4f, 0f, true, true, 0f, -8f)
            moveTo(12f, 14f); lineTo(21f, 14f)
            moveTo(18f, 14f); lineTo(18f, 17f)
            moveTo(21f, 14f); lineTo(21f, 17f)
        }
    }

    val GlobeWorld: ImageVector by lazy {
        geometricIcon("GlobeWorld") {
            moveTo(12f, 3.5f); arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, 17f)
            arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, -17f)
            moveTo(3.8f, 12f); lineTo(20.2f, 12f)
            moveTo(12f, 3.5f); curveTo(15.2f, 6.8f, 15.2f, 17.2f, 12f, 20.5f)
            moveTo(12f, 3.5f); curveTo(8.8f, 6.8f, 8.8f, 17.2f, 12f, 20.5f)
        }
    }

    val SignOut: ImageVector by lazy {
        geometricIcon("SignOut") {
            moveTo(9f, 4f); lineTo(4f, 4f); lineTo(4f, 20f); lineTo(9f, 20f)
            moveTo(15f, 8f); lineTo(20f, 12f); lineTo(15f, 16f)
            moveTo(20f, 12f); lineTo(9f, 12f)
        }
    }

    val EditPen: ImageVector by lazy {
        geometricIcon("EditPen") {
            moveTo(4f, 20f); lineTo(8.5f, 19f); lineTo(19f, 8.5f); lineTo(15.5f, 5f); lineTo(5f, 15.5f); close()
            moveTo(13.5f, 7f); lineTo(17f, 10.5f)
        }
    }

    val TrashDelete: ImageVector by lazy {
        geometricIcon("TrashDelete") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f); lineTo(9f, 7f); close()
            moveTo(6.5f, 7f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(17.5f, 7f)
            moveTo(10f, 11f); lineTo(10f, 16f)
            moveTo(14f, 11f); lineTo(14f, 16f)
        }
    }

    val CloseX: ImageVector by lazy {
        geometricIcon("CloseX") {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        geometricIcon("ChevronRight") {
            moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
        }
    }

    val MoreGrid: ImageVector by lazy {
        geometricIcon("MoreGrid") {
            moveTo(4f, 4f); lineTo(9f, 4f); lineTo(9f, 9f); lineTo(4f, 9f); close()
            moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f); lineTo(15f, 9f); close()
            moveTo(4f, 15f); lineTo(9f, 15f); lineTo(9f, 20f); lineTo(4f, 20f); close()
            moveTo(15f, 15f); lineTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f); close()
        }
    }

    val SettingsGear: ImageVector by lazy {
        geometricIcon("SettingsGear") {
            moveTo(12f, 8.5f); arcToRelative(3.5f, 3.5f, 0f, true, true, 0f, 7f)
            arcToRelative(3.5f, 3.5f, 0f, true, true, 0f, -7f)
            moveTo(12f, 3f); lineTo(12f, 5.5f)
            moveTo(12f, 18.5f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(5.5f, 12f)
            moveTo(18.5f, 12f); lineTo(21f, 12f)
            moveTo(5.6f, 5.6f); lineTo(7.4f, 7.4f)
            moveTo(16.6f, 16.6f); lineTo(18.4f, 18.4f)
            moveTo(18.4f, 5.6f); lineTo(16.6f, 7.4f)
            moveTo(7.4f, 16.6f); lineTo(5.6f, 18.4f)
        }
    }

    val DesktopPc: ImageVector by lazy {
        geometricIcon("DesktopPc") {
            moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 16f); lineTo(3f, 16f); close()
            moveTo(9f, 20f); lineTo(15f, 20f)
            moveTo(12f, 16f); lineTo(12f, 20f)
        }
    }

    val MobilePhone: ImageVector by lazy {
        geometricIcon("MobilePhone") {
            moveTo(7f, 3f); lineTo(17f, 3f); lineTo(17f, 21f); lineTo(7f, 21f); close()
            moveTo(11f, 18f); lineTo(13f, 18f)
        }
    }

    val BellAlert: ImageVector by lazy {
        geometricIcon("BellAlert") {
            moveTo(18f, 16f); lineTo(6f, 16f); lineTo(7.5f, 13.5f); lineTo(7.5f, 10f)
            curveTo(7.5f, 7.2f, 9.5f, 5f, 12f, 5f)
            curveTo(14.5f, 5f, 16.5f, 7.2f, 16.5f, 10f); lineTo(16.5f, 13.5f); close()
            moveTo(10f, 19f); curveTo(10.5f, 20.2f, 13.5f, 20.2f, 14f, 19f)
        }
    }

    val CalculatorTools: ImageVector by lazy {
        geometricIcon("CalculatorTools") {
            moveTo(5f, 3f); lineTo(19f, 3f); lineTo(19f, 21f); lineTo(5f, 21f); close()
            moveTo(8f, 6.5f); lineTo(16f, 6.5f); lineTo(16f, 9.5f); lineTo(8f, 9.5f); close()
            moveTo(8.5f, 13f); lineTo(10f, 13f)
            moveTo(14f, 13f); lineTo(15.5f, 13f)
            moveTo(8.5f, 16.5f); lineTo(10f, 16.5f)
            moveTo(14f, 16.5f); lineTo(15.5f, 16.5f)
        }
    }

    val WrenchMaintenance: ImageVector by lazy {
        geometricIcon("WrenchMaintenance") {
            moveTo(14.7f, 6.3f); arcToRelative(4.5f, 4.5f, 0f, false, false, 6f, 6f)
            moveTo(14.7f, 6.3f); lineTo(17.5f, 9.1f); lineTo(15.1f, 11.5f); lineTo(12.3f, 8.7f)
            moveTo(12.3f, 8.7f); lineTo(5f, 16f); lineTo(8f, 19f); lineTo(15.3f, 11.7f)
        }
    }

    val ShieldLock: ImageVector by lazy {
        geometricIcon("ShieldLock") {
            moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 20f); lineTo(6f, 20f); close()
            moveTo(8.5f, 11f); lineTo(8.5f, 8f)
            curveTo(8.5f, 5.5f, 15.5f, 5.5f, 15.5f, 8f); lineTo(15.5f, 11f)
            moveTo(12f, 14.5f); lineTo(12f, 17f)
        }
    }

    val DownloadCloud: ImageVector by lazy {
        geometricIcon("DownloadCloud") {
            moveTo(12f, 11f); lineTo(12f, 19f)
            moveTo(9f, 16f); lineTo(12f, 19f); lineTo(15f, 16f)
            moveTo(6.5f, 16f); curveTo(4f, 16f, 3f, 14f, 3.5f, 11.8f)
            curveTo(4f, 9.8f, 5.8f, 9f, 7.2f, 9f)
            curveTo(8f, 6.2f, 10.5f, 4.5f, 13.5f, 5f)
            curveTo(16.2f, 5.4f, 18f, 7.5f, 18.2f, 9.8f)
            curveTo(20f, 10.2f, 21f, 11.8f, 20.5f, 13.8f)
            curveTo(20.1f, 15.2f, 19f, 16f, 17.5f, 16f)
        }
    }

    val AttendanceLog: ImageVector by lazy {
        geometricIcon("AttendanceLog") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(8f, 3f); lineTo(8f, 7f)
            moveTo(16f, 3f); lineTo(16f, 7f)
            moveTo(4f, 9.5f); lineTo(20f, 9.5f)
            moveTo(9f, 14.5f); lineTo(11f, 16.5f); lineTo(15.5f, 12f)
        }
    }

    val AuditHistory: ImageVector by lazy {
        geometricIcon("AuditHistory") {
            moveTo(6f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); lineTo(6f, 20f); close()
            moveTo(9f, 8.5f); lineTo(15f, 8.5f)
            moveTo(9f, 12f); lineTo(15f, 12f)
            moveTo(9f, 15.5f); lineTo(13f, 15.5f)
        }
    }

    val TeamChat: ImageVector by lazy {
        geometricIcon("TeamChat") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 16f); lineTo(10f, 16f); lineTo(6f, 20f); lineTo(6f, 16f); lineTo(4f, 16f); close()
            moveTo(8f, 9.5f); lineTo(16f, 9.5f)
            moveTo(8f, 12.5f); lineTo(13f, 12.5f)
        }
    }

    val SendArrow: ImageVector by lazy {
        geometricIcon("SendArrow") {
            moveTo(3f, 11.5f); lineTo(21f, 4f); lineTo(14.5f, 21f); lineTo(11f, 13.5f); close()
            moveTo(11f, 13.5f); lineTo(21f, 4f)
        }
    }

    val SalesOrder: ImageVector by lazy {
        geometricIcon("SalesOrder") {
            moveTo(4f, 18f); lineTo(9f, 13f); lineTo(13f, 16f); lineTo(20f, 7f)
            moveTo(15f, 7f); lineTo(20f, 7f); lineTo(20f, 12f)
            moveTo(4f, 20f); lineTo(20f, 20f)
        }
    }

    val NpdSpark: ImageVector by lazy {
        geometricIcon("NpdSpark") {
            moveTo(9f, 18f); lineTo(15f, 18f)
            moveTo(10f, 21f); lineTo(14f, 21f)
            moveTo(12f, 3f); lineTo(12f, 5f)
            moveTo(8.5f, 14.5f); curveTo(7f, 13.3f, 6.5f, 11.2f, 7.2f, 9.2f)
            curveTo(8f, 7.2f, 10f, 6f, 12f, 6f)
            curveTo(14f, 6f, 16f, 7.2f, 16.8f, 9.2f)
            curveTo(17.5f, 11.2f, 17f, 13.3f, 15.5f, 14.5f)
            lineTo(15f, 18f); lineTo(9f, 18f); close()
            moveTo(4f, 11f); lineTo(2.5f, 11f)
            moveTo(21.5f, 11f); lineTo(20f, 11f)
        }
    }

    val ReportChart: ImageVector by lazy {
        geometricIcon("ReportChart") {
            moveTo(4f, 4f); lineTo(4f, 20f); lineTo(20f, 20f)
            moveTo(8f, 16f); lineTo(8f, 11f)
            moveTo(12.5f, 16f); lineTo(12.5f, 7f)
            moveTo(17f, 16f); lineTo(17f, 9.5f)
        }
    }

    val ImagePhoto: ImageVector by lazy {
        geometricIcon("ImagePhoto") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(8.5f, 9f); arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, 3f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, -3f)
            moveTo(5f, 17f); lineTo(10f, 12.5f); lineTo(13.5f, 15.5f); lineTo(16f, 13f); lineTo(19.5f, 17f)
        }
    }

    val CopyDoc: ImageVector by lazy {
        geometricIcon("CopyDoc") {
            moveTo(9f, 9f); lineTo(19f, 9f); lineTo(19f, 20f); lineTo(9f, 20f); close()
            moveTo(5f, 15f); lineTo(5f, 4f); lineTo(15f, 4f)
        }
    }

    val MicVoice: ImageVector by lazy {
        geometricIcon("MicVoice") {
            moveTo(9f, 6f); arcToRelative(3f, 3f, 0f, true, true, 6f, 0f)
            lineTo(15f, 11f); arcToRelative(3f, 3f, 0f, true, true, -6f, 0f); close()
            moveTo(6f, 11f); curveTo(6f, 14.5f, 8.7f, 16.5f, 12f, 16.5f)
            curveTo(15.3f, 16.5f, 18f, 14.5f, 18f, 11f)
            moveTo(12f, 16.5f); lineTo(12f, 20.5f)
            moveTo(9f, 20.5f); lineTo(15f, 20.5f)
        }
    }

    val SpeakerAudio: ImageVector by lazy {
        geometricIcon("SpeakerAudio") {
            moveTo(4f, 9.5f); lineTo(8f, 9.5f); lineTo(13f, 5.5f); lineTo(13f, 18.5f); lineTo(8f, 14.5f); lineTo(4f, 14.5f); close()
            moveTo(16.5f, 8.5f); curveTo(18.2f, 10.2f, 18.2f, 13.8f, 16.5f, 15.5f)
            moveTo(19f, 6f); curveTo(21.8f, 9f, 21.8f, 15f, 19f, 18f)
        }
    }

    val HelpBook: ImageVector by lazy {
        geometricIcon("HelpBook") {
            moveTo(12f, 4f); arcToRelative(8f, 8f, 0f, true, true, 0f, 16f)
            arcToRelative(8f, 8f, 0f, true, true, 0f, -16f)
            moveTo(9.8f, 9.2f); curveTo(9.8f, 7.8f, 11f, 7f, 12.2f, 7f)
            curveTo(13.6f, 7f, 14.5f, 7.9f, 14.5f, 9.1f)
            curveTo(14.5f, 10.5f, 12f, 11.2f, 12f, 13f)
            moveTo(12f, 16.5f); lineTo(12f, 16.9f)
        }
    }

    val StarFavorite: ImageVector by lazy {
        geometricIcon("StarFavorite") {
            moveTo(12f, 3.5f); lineTo(14.6f, 8.8f); lineTo(20.5f, 9.6f)
            lineTo(16.2f, 13.8f); lineTo(17.2f, 19.6f); lineTo(12f, 16.9f)
            lineTo(6.8f, 19.6f); lineTo(7.8f, 13.8f); lineTo(3.5f, 9.6f)
            lineTo(9.4f, 8.8f); close()
        }
    }

    val TranslateLang: ImageVector by lazy {
        geometricIcon("TranslateLang") {
            moveTo(4f, 6f); lineTo(14f, 6f)
            moveTo(9f, 4f); lineTo(9f, 6f)
            moveTo(12f, 6f); curveTo(11f, 10.5f, 8f, 13.5f, 5f, 15f)
            moveTo(7f, 9.5f); curveTo(8.5f, 11.8f, 10.5f, 13.5f, 12.5f, 14.5f)
            moveTo(13.5f, 19.5f); lineTo(16.8f, 11f); lineTo(20f, 19.5f)
            moveTo(14.6f, 17f); lineTo(18.9f, 17f)
        }
    }

    val PlayArrow: ImageVector by lazy {
        geometricIcon("PlayArrow") {
            moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close()
        }
    }

    val PauseBars: ImageVector by lazy {
        geometricIcon("PauseBars") {
            moveTo(7f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(7f, 19f); close()
            moveTo(14f, 5f); lineTo(17f, 5f); lineTo(17f, 19f); lineTo(14f, 19f); close()
        }
    }

    val StopSquare: ImageVector by lazy {
        geometricIcon("StopSquare") {
            moveTo(6f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(6f, 18f); close()
        }
    }

    val ThumbUp: ImageVector by lazy {
        geometricIcon("ThumbUp") {
            moveTo(7f, 10f); lineTo(7f, 20f); lineTo(4f, 20f); lineTo(4f, 10f); close()
            moveTo(7f, 10f); lineTo(11.5f, 4f); lineTo(13.5f, 4.8f); lineTo(12.2f, 9.5f)
            lineTo(19f, 9.5f); lineTo(20f, 11.5f); lineTo(18.5f, 19f); lineTo(17f, 20f); lineTo(7f, 20f)
        }
    }

    val ThumbDown: ImageVector by lazy {
        geometricIcon("ThumbDown") {
            moveTo(7f, 4f); lineTo(7f, 14f); lineTo(4f, 14f); lineTo(4f, 4f); close()
            moveTo(7f, 14f); lineTo(11.5f, 20f); lineTo(13.5f, 19.2f); lineTo(12.2f, 14.5f)
            lineTo(19f, 14.5f); lineTo(20f, 12.5f); lineTo(18.5f, 5f); lineTo(17f, 4f); lineTo(7f, 4f)
        }
    }

    val TrainCap: ImageVector by lazy {
        geometricIcon("TrainCap") {
            moveTo(2f, 9f); lineTo(12f, 4.5f); lineTo(22f, 9f); lineTo(12f, 13.5f); close()
            moveTo(6f, 11.2f); lineTo(6f, 16.5f); curveTo(8.5f, 18.5f, 15.5f, 18.5f, 18f, 16.5f); lineTo(18f, 11.2f)
            moveTo(21f, 9.5f); lineTo(21f, 16f)
        }
    }

    val MoreVertical: ImageVector by lazy {
        geometricIcon("MoreVertical") {
            moveTo(12f, 5.5f); arcToRelative(1.2f, 1.2f, 0f, true, true, 0f, 0.1f); close()
            moveTo(12f, 12f); arcToRelative(1.2f, 1.2f, 0f, true, true, 0f, 0.1f); close()
            moveTo(12f, 18.5f); arcToRelative(1.2f, 1.2f, 0f, true, true, 0f, 0.1f); close()
        }
    }

    val RotateBack: ImageVector by lazy {
        geometricIcon("RotateBack") {
            moveTo(4f, 6f); lineTo(4f, 11f); lineTo(9f, 11f)
            moveTo(5.2f, 9.8f)
            curveTo(6.6f, 6.6f, 9.8f, 4.8f, 13.3f, 5.3f)
            curveTo(17.1f, 5.9f, 19.8f, 9.3f, 19.4f, 13.1f)
            curveTo(19.0f, 16.9f, 15.8f, 19.6f, 12.0f, 19.5f)
            curveTo(9.4f, 19.4f, 7.1f, 18.1f, 5.8f, 16.0f)
        }
    }

    val PlusAdd: ImageVector get() = Plus
    val Download: ImageVector get() = ExportCsv
    val DescriptionDoc: ImageVector get() = AuditHistory

    // Manufacturing Stage Geometric Icon Mapper (19 stages)
    fun forProcessStage(stageName: String): ImageVector = when {
        stageName.contains("Inward", true) -> Store
        stageName.contains("Cut", true) || stageName.contains("Forg", true) -> Production
        stageName.contains("Machin", true) || stageName.contains("Drill", true) || stageName.contains("VMC", true) -> Configuration
        stageName.contains("Blast", true) || stageName.contains("Heat", true) || stageName.contains("Polish", true) || stageName.contains("Phosphat", true) || stageName.contains("Weld", true) -> ValveProcess
        stageName.contains("Radio", true) || stageName.contains("MPI", true) || stageName.contains("UT", true) || stageName.contains("DP", true) || stageName.contains("PMI", true) || stageName.contains("Inspect", true) -> QualityNdt
        stageName.contains("Test", true) -> PressureGauge
        stageName.contains("Assembl", true) -> ItemMaster
        else -> ValveProcess
    }
}
