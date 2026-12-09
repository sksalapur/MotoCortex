package com.motocortex.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom sharp vector iconography for navigation, diagnostics, and motorcycle cockpit controls.
 */
object MotoIcons {

    val HudGauge: ImageVector by lazy {
        ImageVector.Builder("HudGauge", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.9f, 19.1f)
                arcTo(10f, 10f, 0f, isMoreThanHalf = true, isPositiveArc = true, 19.1f, 19.1f)
                moveTo(12f, 12f)
                lineTo(16.5f, 7.5f)
                moveTo(9f, 18f)
                lineTo(15f, 18f)
            }
        }.build()
    }

    val Diagnostics: ImageVector by lazy {
        ImageVector.Builder("Diagnostics", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14.7f, 6.3f)
                arcTo(4.2f, 4.2f, 0f, false, false, 9.1f, 11.9f)
                lineTo(4.5f, 16.5f)
                arcTo(1.5f, 1.5f, 0f, false, false, 6.6f, 18.6f)
                lineTo(11.2f, 14f)
                arcTo(4.2f, 4.2f, 0f, false, false, 16.8f, 8.4f)
                lineTo(14.2f, 11f)
                lineTo(12.5f, 9.3f)
                close()
            }
        }.build()
    }

    val TripsRoute: ImageVector by lazy {
        ImageVector.Builder("TripsRoute", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 18f)
                arcTo(2f, 2f, 0f, true, true, 5f, 14f)
                arcTo(2f, 2f, 0f, true, true, 5f, 18f)
                moveTo(19f, 10f)
                arcTo(2f, 2f, 0f, true, true, 19f, 6f)
                arcTo(2f, 2f, 0f, true, true, 19f, 10f)
                moveTo(7f, 16f)
                lineTo(12f, 16f)
                quadTo(15f, 16f, 15f, 12f)
                quadTo(15f, 8f, 17f, 8f)
            }
        }.build()
    }

    val SettingsGear: ImageVector by lazy {
        ImageVector.Builder("SettingsGear", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 15f)
                arcTo(3f, 3f, 0f, true, true, 12f, 9f)
                arcTo(3f, 3f, 0f, true, true, 12f, 15f)
                moveTo(12f, 3f)
                lineTo(12f, 5.2f)
                moveTo(12f, 18.8f)
                lineTo(12f, 21f)
                moveTo(3f, 12f)
                lineTo(5.2f, 12f)
                moveTo(18.8f, 12f)
                lineTo(21f, 12f)
                moveTo(5.6f, 5.6f)
                lineTo(7.2f, 7.2f)
                moveTo(16.8f, 16.8f)
                lineTo(18.4f, 18.4f)
                moveTo(18.4f, 5.6f)
                lineTo(16.8f, 7.2f)
                moveTo(7.2f, 16.8f)
                lineTo(5.6f, 18.4f)
            }
        }.build()
    }

    val BoltPower: ImageVector by lazy {
        ImageVector.Builder("BoltPower", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(13f, 3f)
                lineTo(5f, 14f)
                lineTo(11.5f, 14f)
                lineTo(10.5f, 21f)
                lineTo(19f, 10f)
                lineTo(12.5f, 10f)
                close()
            }
        }.build()
    }

    val FuelDrop: ImageVector by lazy {
        ImageVector.Builder("FuelDrop", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                quadTo(18f, 10f, 18f, 14.5f)
                arcTo(6f, 6f, 0f, true, true, 6f, 14.5f)
                quadTo(6f, 10f, 12f, 3f)
                close()
            }
        }.build()
    }

    val ImuAxis: ImageVector by lazy {
        ImageVector.Builder("ImuAxis", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(12f, 21f)
                moveTo(4f, 12f)
                lineTo(20f, 12f)
                moveTo(7.5f, 7.5f)
                arcTo(6.4f, 6.4f, 0f, false, true, 16.5f, 16.5f)
            }
        }.build()
    }

    val ThrottleDial: ImageVector by lazy {
        ImageVector.Builder("ThrottleDial", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 15f)
                arcTo(6.5f, 6.5f, 0f, true, true, 18f, 15f)
                moveTo(12f, 15f)
                lineTo(16.5f, 10.5f)
            }
        }.build()
    }

    val ArrowLeft: ImageVector by lazy {
        ImageVector.Builder("ArrowLeft", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 6f)
                lineTo(9f, 12f)
                lineTo(15f, 18f)
            }
        }.build()
    }

    val ChevronRight: ImageVector by lazy {
        ImageVector.Builder("ChevronRight", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 6f)
                lineTo(15f, 12f)
                lineTo(9f, 18f)
            }
        }.build()
    }

    val ArchiveZip: ImageVector by lazy {
        ImageVector.Builder("ArchiveZip", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                lineTo(20f, 7f)
                lineTo(19f, 20f)
                lineTo(5f, 20f)
                close()
                moveTo(3f, 4f)
                lineTo(21f, 4f)
                lineTo(21f, 7f)
                lineTo(3f, 7f)
                close()
                moveTo(10f, 12f)
                lineTo(14f, 12f)
            }
        }.build()
    }

    val Expand: ImageVector by lazy {
        ImageVector.Builder("Expand", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 9f)
                moveTo(20f, 4f)
                lineTo(14f, 10f)
                moveTo(9f, 20f)
                lineTo(4f, 20f)
                lineTo(4f, 15f)
                moveTo(4f, 20f)
                lineTo(10f, 14f)
            }
        }.build()
    }
}
