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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jecfalo.music.library.ArtistParser
import com.jecfalo.music.library.SongItem
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.DividerGray
import com.jecfalo.music.theme.MutedGray
import com.jecfalo.music.theme.TrueBlack

@Composable
fun RecentlyPlayedSection(
    recentSongs: List<Song>,
    onShowAllClick: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onFavoriteToggle: (Long) -> Unit,
    onGoToAlbum: (String) -> Unit,
    onGoToArtist: (String) -> Unit
) {
    val previewSongs = remember(recentSongs) { recentSongs.take(10) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Últimas reproducidas",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (recentSongs.isNotEmpty()) {
                Text(
                    text = "Mostrar todo",
                    color = AuraYellow,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onShowAllClick)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        if (previewSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF18181C))
                    .padding(horizontal = 16.dp, vertical = 18.dp)
            ) {
                Text(
                    text = "Aún no has reproducido canciones. Reproduce tu música para ver el historial aquí.",
                    color = MutedGray,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        } else {
            previewSongs.forEach { song ->
                SongItem(
                    song = song,
                    onClick = { onSongClick(song, recentSongs) },
                    onFavoriteToggle = { onFavoriteToggle(song.id) },
                    onGoToAlbum = { onGoToAlbum(song.album) },
                    onGoToArtist = { onGoToArtist(ArtistParser.resolveSongOwner(song)) }
                )
                HorizontalDivider(
                    color = DividerGray,
                    thickness = 0.7.dp,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun RecentlyPlayedAllScreen(
    recentSongs: List<Song>,
    isShuffleEnabled: Boolean,
    onPlayClick: () -> Unit,
    onToggleShuffle: () -> Unit,
    onBack: () -> Unit,
    onSongSelected: (Song, List<Song>) -> Unit,
    onFavoriteToggle: (Long) -> Unit,
    onGoToAlbum: (String) -> Unit,
    onGoToArtist: (String) -> Unit,
    listState: LazyListState = rememberLazyListState()
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TrueBlack)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 48.dp, start = 12.dp, end = 24.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Atrás",
                    tint = Color.White
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Últimas reproducidas",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        HomePlaybackControlsRow(
            isShuffleEnabled = isShuffleEnabled,
            onPlayClick = onPlayClick,
            onToggleShuffle = onToggleShuffle,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
        )

        if (recentSongs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "No hay reproducciones recientes.", color = Color.LightGray)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(items = recentSongs, key = { it.id }) { song ->
                    SongItem(
                        song = song,
                        onClick = { onSongSelected(song, recentSongs) },
                        onFavoriteToggle = { onFavoriteToggle(song.id) },
                        onGoToAlbum = { onGoToAlbum(song.album) },
                        onGoToArtist = { onGoToArtist(ArtistParser.resolveSongOwner(song)) }
                    )
                    HorizontalDivider(
                        color = DividerGray,
                        thickness = 0.7.dp,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
        }
    }
}
