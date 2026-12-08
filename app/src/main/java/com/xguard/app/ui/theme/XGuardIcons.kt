package com.xguard.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object XGuardIcons {

    /**
     * Minimalist geometric monochrome shield emblem representing X-Guard's local device lock layer.
     */
    val ShieldLogo: ImageVector by lazy {
        strokeIcon("XGuardShieldLogo") {
            shieldOutline()
            moveTo(9.2f, 9.2f)
            lineTo(14.8f, 14.8f)
            moveTo(14.8f, 9.2f)
            lineTo(9.2f, 14.8f)
        }
    }

    val ShieldArmed: ImageVector by lazy {
        strokeIcon("XGuardShieldArmed") {
            shieldOutline()
            moveTo(8.8f, 12.2f)
            lineTo(11.1f, 14.5f)
            lineTo(15.5f, 9.6f)
        }
    }

    val ShieldAttention: ImageVector by lazy {
        strokeIcon("XGuardShieldAttention") {
            shieldOutline()
            moveTo(12f, 7.8f)
            verticalLineTo(12.6f)
            moveTo(12f, 15.8f)
            lineTo(12f, 16f)
        }
    }

    val ShieldDisabled: ImageVector by lazy {
        strokeIcon("XGuardShieldDisabled") {
            shieldOutline()
            moveTo(4.5f, 4.5f)
            lineTo(19.5f, 19.5f)
        }
    }

    val CheckCircle: ImageVector by lazy {
        strokeIcon("XGuardCheckCircle") {
            circleOutline(cx = 12f, cy = 12f, r = 9f)
            moveTo(8.5f, 12.3f)
            lineTo(10.8f, 14.6f)
            lineTo(15.7f, 9.5f)
        }
    }

    val Warning: ImageVector by lazy {
        strokeIcon("XGuardWarning") {
            moveTo(12f, 3.8f)
            lineTo(20.6f, 19.2f)
            horizontalLineTo(3.4f)
            close()
            moveTo(12f, 9.5f)
            verticalLineTo(13.5f)
            moveTo(12f, 16.4f)
            lineTo(12f, 16.6f)
        }
    }

    val Error: ImageVector by lazy {
        strokeIcon("XGuardError") {
            circleOutline(cx = 12f, cy = 12f, r = 9f)
            moveTo(12f, 8f)
            verticalLineTo(12.8f)
            moveTo(12f, 15.8f)
            lineTo(12f, 16f)
        }
    }

    val Admin: ImageVector by lazy {
        strokeIcon("XGuardAdmin") {
            shieldOutline()
            circleOutline(cx = 12f, cy = 9.5f, r = 2.1f)
            moveTo(8.3f, 16.2f)
            curveTo(8.9f, 14.2f, 15.1f, 14.2f, 15.7f, 16.2f)
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("XGuardLock") {
            moveTo(6.5f, 10.5f)
            horizontalLineTo(17.5f)
            verticalLineTo(19.5f)
            horizontalLineTo(6.5f)
            close()
            moveTo(8.5f, 10.5f)
            verticalLineTo(7.5f)
            curveTo(8.5f, 4.8f, 15.5f, 4.8f, 15.5f, 7.5f)
            verticalLineTo(10.5f)
            moveTo(12f, 14.2f)
            verticalLineTo(16f)
        }
    }

    val Notifications: ImageVector by lazy {
        strokeIcon("XGuardNotifications") {
            moveTo(18f, 9f)
            curveTo(18f, 5.4f, 15.4f, 3.2f, 12f, 3.2f)
            curveTo(8.6f, 3.2f, 6f, 5.4f, 6f, 9f)
            curveTo(6f, 13.8f, 4.2f, 16f, 4.2f, 16f)
            horizontalLineTo(19.8f)
            curveTo(19.8f, 16f, 18f, 13.8f, 18f, 9f)
            close()
            moveTo(10f, 19f)
            curveTo(10.5f, 20.5f, 13.5f, 20.5f, 14f, 19f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("XGuardChevronRight") {
            moveTo(9.5f, 6f)
            lineTo(15.5f, 12f)
            lineTo(9.5f, 18f)
        }
    }

    val Info: ImageVector by lazy {
        strokeIcon("XGuardInfo") {
            circleOutline(cx = 12f, cy = 12f, r = 9f)
            moveTo(12f, 8.2f)
            lineTo(12f, 8.4f)
            moveTo(12f, 11.4f)
            verticalLineTo(16.2f)
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("XGuardHistory") {
            moveTo(4.2f, 10.5f)
            curveTo(5f, 6.2f, 8.8f, 3.5f, 13f, 3.8f)
            curveTo(17.5f, 4.2f, 20.8f, 8f, 20.5f, 12.5f)
            curveTo(20.2f, 17f, 16.5f, 20.3f, 12f, 20.2f)
            curveTo(8.6f, 20.1f, 5.8f, 18f, 4.6f, 15f)
            moveTo(4f, 6.5f)
            verticalLineTo(10.6f)
            horizontalLineTo(8f)
            moveTo(12.2f, 7.8f)
            verticalLineTo(12.2f)
            lineTo(15.2f, 14f)
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("XGuardSettings") {
            circleOutline(cx = 12f, cy = 12f, r = 3.2f)
            circleOutline(cx = 12f, cy = 12f, r = 7.4f)
            moveTo(12f, 2.5f)
            verticalLineTo(4.5f)
            moveTo(12f, 19.5f)
            verticalLineTo(21.5f)
            moveTo(2.5f, 12f)
            horizontalLineTo(4.5f)
            moveTo(19.5f, 12f)
            horizontalLineTo(21.5f)
        }
    }

    val ArrowBack: ImageVector by lazy {
        strokeIcon("XGuardArrowBack") {
            moveTo(19f, 12f)
            horizontalLineTo(5.5f)
            moveTo(11.2f, 6.2f)
            lineTo(5.2f, 12f)
            lineTo(11.2f, 17.8f)
        }
    }

    val Delete: ImageVector by lazy {
        strokeIcon("XGuardDelete") {
            moveTo(5f, 6.5f)
            horizontalLineTo(19f)
            moveTo(9.5f, 6.5f)
            verticalLineTo(4.2f)
            horizontalLineTo(14.5f)
            verticalLineTo(6.5f)
            moveTo(7f, 6.5f)
            lineTo(8f, 19.5f)
            horizontalLineTo(16f)
            lineTo(17f, 6.5f)
            moveTo(10.5f, 10.2f)
            verticalLineTo(16f)
            moveTo(13.5f, 10.2f)
            verticalLineTo(16f)
        }
    }

    val Refresh: ImageVector by lazy {
        strokeIcon("XGuardRefresh") {
            moveTo(19.5f, 10.5f)
            curveTo(18.7f, 6.4f, 15f, 3.6f, 10.8f, 4f)
            curveTo(6.6f, 4.4f, 3.6f, 8.2f, 4f, 12.5f)
            curveTo(4.4f, 16.8f, 8.2f, 19.8f, 12.5f, 19.5f)
            curveTo(15.8f, 19.2f, 18.4f, 17.1f, 19.4f, 14.2f)
            moveTo(19.8f, 6.2f)
            verticalLineTo(10.6f)
            horizontalLineTo(15.4f)
        }
    }

    val Location: ImageVector by lazy {
        strokeIcon("XGuardLocation") {
            moveTo(12f, 21f)
            curveTo(12f, 21f, 18f, 14.8f, 18f, 9.8f)
            curveTo(18f, 6.2f, 15.3f, 3.5f, 12f, 3.5f)
            curveTo(8.7f, 3.5f, 6f, 6.2f, 6f, 9.8f)
            curveTo(6f, 14.8f, 12f, 21f, 12f, 21f)
            close()
            circleOutline(cx = 12f, cy = 9.5f, r = 2.2f)
        }
    }

    val Camera: ImageVector by lazy {
        strokeIcon("XGuardCamera") {
            moveTo(3.5f, 8f)
            horizontalLineTo(7.5f)
            lineTo(9.2f, 5.5f)
            horizontalLineTo(14.8f)
            lineTo(16.5f, 8f)
            horizontalLineTo(20.5f)
            verticalLineTo(19f)
            horizontalLineTo(3.5f)
            close()
            circleOutline(cx = 12f, cy = 13.5f, r = 3.2f)
        }
    }

    val Visibility: ImageVector by lazy {
        strokeIcon("XGuardVisibility") {
            moveTo(2.5f, 12f)
            curveTo(5.2f, 7.2f, 18.8f, 7.2f, 21.5f, 12f)
            curveTo(18.8f, 16.8f, 5.2f, 16.8f, 2.5f, 12f)
            close()
            circleOutline(cx = 12f, cy = 12f, r = 2.6f)
        }
    }

    val VisibilityOff: ImageVector by lazy {
        strokeIcon("XGuardVisibilityOff") {
            moveTo(4f, 4f)
            lineTo(20f, 20f)
            moveTo(9.8f, 7.3f)
            curveTo(13.6f, 6.6f, 18.7f, 8.2f, 21.5f, 12f)
            curveTo(20.1f, 14f, 18.2f, 15.4f, 16.2f, 16.1f)
            moveTo(13.6f, 16.8f)
            curveTo(9.8f, 17.3f, 5.1f, 15.6f, 2.5f, 12f)
            curveTo(3.6f, 10.4f, 5f, 9.2f, 6.6f, 8.3f)
        }
    }

    val Play: ImageVector by lazy {
        strokeIcon("XGuardPlay") {
            moveTo(7.5f, 5.5f)
            lineTo(18.5f, 12f)
            lineTo(7.5f, 18.5f)
            close()
        }
    }

    val Stop: ImageVector by lazy {
        strokeIcon("XGuardStop") {
            moveTo(7f, 7f)
            horizontalLineTo(17f)
            verticalLineTo(17f)
            horizontalLineTo(7f)
            close()
        }
    }

    private fun strokeIcon(
        name: String,
        buildPath: PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = buildPath,
        )
    }.build()

    private fun PathBuilder.shieldOutline() {
        moveTo(12f, 2.5f)
        lineTo(19.5f, 5.5f)
        verticalLineTo(11.5f)
        curveTo(19.5f, 16.4f, 16.3f, 20.1f, 12f, 21.5f)
        curveTo(7.7f, 20.1f, 4.5f, 16.4f, 4.5f, 11.5f)
        verticalLineTo(5.5f)
        close()
    }

    private fun PathBuilder.circleOutline(cx: Float, cy: Float, r: Float) {
        moveTo(cx + r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx + r, cy)
    }
}
