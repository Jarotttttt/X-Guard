package com.xguard.app.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.xguard.app.R
import com.xguard.app.ui.theme.XGuardIcons

enum class TopLevelDestination(
    val route: String,
    @param:StringRes @get:StringRes val labelResId: Int,
) {
    DASHBOARD(
        route = XGuardRoutes.DASHBOARD,
        labelResId = R.string.nav_dashboard,
    ),
    HISTORY(
        route = XGuardRoutes.HISTORY,
        labelResId = R.string.nav_history,
    ),
    SETTINGS(
        route = XGuardRoutes.SETTINGS,
        labelResId = R.string.nav_settings,
    ),
    ;

    val icon: ImageVector
        get() = when (this) {
            DASHBOARD -> XGuardIcons.ShieldLogo
            HISTORY -> XGuardIcons.History
            SETTINGS -> XGuardIcons.Settings
        }

    companion object {
        fun fromRoute(route: String?): TopLevelDestination? =
            entries.firstOrNull { it.route == route }
    }
}
