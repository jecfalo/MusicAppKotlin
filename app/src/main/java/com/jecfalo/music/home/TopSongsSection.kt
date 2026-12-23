package com.jecfalo.music.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jecfalo.music.library.ArtistParser
import com.jecfalo.music.library.SongItem
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.library.model.getArtModel
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.DividerGray
import com.jecfalo.music.theme.HiResGold
import com.jecfalo.music.theme.MutedGray
import com.jecfalo.music.theme.TrueBlack

@Composable
fun TopSongsSection(
    topSongs: List<Song>,
    playCounts: Map<Long, Int>,
    onSongClick: (Song, List<Song>) -> Unit
) {
    val columns = remember(topSongs) { topSongs.chunked(4) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Top canciones",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
        )

        if (columns.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF18181C))
                    .padding(horizontal = 16.dp, vertical = 18.dp)
            ) {
                Text(
                    text = "Las canciones que escuches al menos al 80% aparecerán aquí como tu top.",
                    color = MutedGray,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(
                    items = columns,
                    key = { index, col -> "top_col_${index}_${col.firstOrNull()?.id ?: 0L}" }
                ) { _, columnSongs ->
                    Column(
                        modifier = Modifier.width(304.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        columnSongs.forEach { song ->
                            TopSongRow(
                                song = song,
                                playCount = playCounts[song.id] ?: 0,
                                onClick = { onSongClick(song, topSongs) }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun TopSongRow(
    song: Song,
    playCount: Int,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val artRequest = remember(song.id, song.albumId) {
        ImageRequest.Builder(context)
            .data(song.getArtModel(context))
            .size(160, 160)
            .crossfade(true)
            .build()
    }
    val formattedArtist = remember(song.id, song.artist) {
        ArtistParser.formatArtistForDisplay(song.artist)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.DarkGray),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = artRequest,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formattedArtist,
                color = Color(0xFFA0A0A0),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (playCount > 0) {
            Text(
                text = "${playCount}×",
                color = HiResGold.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
fun TopSongsScreen(
    topSongs: List<Song>,
    playCounts: Map<Long, Int>,
    onShuffleClick: (List<Song>) -> Unit,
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
                text = "Canciones más reproducidas",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Button(
            onClick = { onShuffleClick(topSongs) },
            enabled = topSongs.isNotEmpty(),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 10.dp)
                .height(46.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AuraYellow,
                contentColor = TrueBlack,
                disabledContainerColor = Color(0xFF242428),
                disabledContentColor = MutedGray
            )
        ) {
            Icon(
                imageVector = Icons.Filled.Shuffle,
                contentDescription = "Reproducción Aleatoria",
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Reproducción Aleatoria",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (topSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Las canciones que escuches al menos al 80% aparecerán aquí como tu top.",
                    color = Color.LightGray
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                itemsIndexed(
                    items = topSongs,
                    key = { _, song -> song.id }
                ) { index, song ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = HiResGold,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(start = 20.dp)
                                .width(22.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            SongItem(
                                song = song,
                                onClick = { onSongSelected(song, topSongs) },
                                onFavoriteToggle = { onFavoriteToggle(song.id) },
                                onGoToAlbum = { onGoToAlbum(song.album) },
                                onGoToArtist = { onGoToArtist(ArtistParser.resolveSongOwner(song)) }
                            )
                        }
                        val count = playCounts[song.id] ?: 0
                        if (count > 0) {
                            Text(
                                text = "${count}×",
                                color = HiResGold.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(end = 20.dp)
                            )
                        }
                    }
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
