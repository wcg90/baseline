package com.baseline.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Science
import androidx.compose.ui.graphics.vector.ImageVector

enum class AppDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector? = null,
    val unselectedIcon: ImageVector? = null,
) {
    Today(
        route = "today",
        label = "Today",
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    Trends(
        route = "trends",
        label = "Trends",
        selectedIcon = Icons.Filled.Insights,
        unselectedIcon = Icons.Outlined.Insights,
    ),
    Impacts(
        route = "impacts",
        label = "Impacts",
        selectedIcon = Icons.Filled.Science,
        unselectedIcon = Icons.Outlined.Science,
    ),
    Settings(
        route = "settings",
        label = "Settings",
    );

    companion object {
        val bottomTabs = listOf(Today, Trends, Impacts)

        fun fromRoute(route: String?): AppDestination {
            return entries.firstOrNull { it.route == route } ?: Today
        }
    }
}
