package com.jecfalo.music

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.BottomNavBg
import com.jecfalo.music.theme.TrueBlack

enum class MainBottomTab(val label: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Filled.Home),
    ALBUMS("Álbumes", Icons.Filled.Album),
    ARTISTS("Artistas", Icons.Filled.Person),
    FAVORITES("Favoritos", Icons.Filled.Favorite),
    SETTINGS("Ajustes", Icons.Filled.Settings)
}

@Composable
fun AuraBottomNavigationBar(
    selectedTab: MainBottomTab,
    onTabSelected: (MainBottomTab) -> Unit
) {
    NavigationBar(
        containerColor = BottomNavBg,
        tonalElevation = 0.dp
    ) {
        MainBottomTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            NavigationBarItem(
                selected = isSelected,
                onClick = { onTabSelected(tab) },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label
                    )
                },
                label = {
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = TrueBlack,
                    selectedTextColor = AuraYellow,
                    indicatorColor = AuraYellow,
                    unselectedIconColor = Color.White,
                    unselectedTextColor = Color(0xFFCFD4DC)
                )
            )
        }
    }
}
