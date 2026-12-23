package com.jecfalo.music.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.DividerGray
import com.jecfalo.music.theme.MutedGray

/**
 * Pantalla Inicio modular con divisiones claras:
 * - Botón "Todas las canciones" (abre vista con buscador y botones de reproducción/aleatorio)
 * - Botón "Canciones más reproducidas"
 * - Carrusel "Recientes" (4 filas x 4 columnas de canciones y artistas recientes)
 * - Botón "Agregado recientemente"
 */
@Composable
fun HomeScreen(
    totalSongsCount: Int,
    topSongsCount: Int,
    recentCarouselItems: List<RecentCarouselItem>,
    recentlyPlayedSongs: List<Song>,
    onOpenAllSongs: () -> Unit,
    onOpenTopSongs: () -> Unit,
    onSongSelected: (Song, List<Song>) -> Unit,
    onArtistClick: (String) -> Unit,
    onShowAllRecent: () -> Unit,
    onOpenRecentlyAdded: () -> Unit,
    listState: LazyListState = rememberLazyListState()
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)
    ) {
        item(key = "home_quick_access_section") {
            Column(modifier = Modifier.fillMaxWidth()) {
                HomeActionCard(
                    title = "Todas las canciones",
                    subtitle = if (totalSongsCount == 1) {
                        "1 canción • Buscar y reproducir"
                    } else {
                        "$totalSongsCount canciones • Buscar y reproducir"
                    },
                    icon = Icons.Filled.MusicNote,
                    onClick = onOpenAllSongs
                )
                Spacer(modifier = Modifier.height(10.dp))
                HomeActionCard(
                    title = "Canciones más reproducidas",
                    subtitle = if (topSongsCount > 0) {
                        if (topSongsCount == 1) "1 canción en tu top" else "$topSongsCount canciones en tu top"
                    } else {
                        "Tus canciones más escuchadas"
                    },
                    icon = Icons.Filled.Equalizer,
                    onClick = onOpenTopSongs
                )
            }
        }

        item(key = "home_divider_1") {
            HorizontalDivider(
                color = DividerGray,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)
            )
        }

        item(key = "home_recent_carousel_section") {
            RecentMixedCarouselSection(
                items = recentCarouselItems,
                recentSongs = recentlyPlayedSongs,
                onShowAllClick = onShowAllRecent,
                onSongClick = onSongSelected,
                onArtistClick = onArtistClick
            )
        }

        item(key = "home_divider_2") {
            HorizontalDivider(
                color = DividerGray,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp)
            )
        }

        item(key = "recently_added_section") {
            RecentlyAddedSection(
                onOpenRecentlyAdded = onOpenRecentlyAdded
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HomeActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1A1A1E))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AuraYellow.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AuraYellow,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = MutedGray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.7f)
        )
    }
}
