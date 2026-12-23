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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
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
import com.jecfalo.music.library.model.Artist
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.library.model.getArtModel
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.MutedGray

sealed class RecentCarouselItem {
    data class SongEntry(val song: Song) : RecentCarouselItem()
    data class ArtistEntry(val artist: Artist) : RecentCarouselItem()
}

/**
 * Builds up to [maxColumns] * [rowsPerColumn] items (default 4x4 = 16) interleaving
 * recently played songs and recently played unique artists.
 */
fun buildRecentCarouselItems(
    recentlyPlayedSongs: List<Song>,
    artistCatalog: List<Artist>,
    albumOwners: Map<String, String?>,
    maxColumns: Int = 4,
    rowsPerColumn: Int = 4
): List<RecentCarouselItem> {
    if (recentlyPlayedSongs.isEmpty() || maxColumns <= 0 || rowsPerColumn <= 0) {
        return emptyList()
    }

    val maxItems = maxColumns * rowsPerColumn
    val catalogByKey = HashMap<String, Artist>(artistCatalog.size * 2)
    for (artist in artistCatalog) {
        catalogByKey[ArtistParser.canonicalArtistKey(artist.name)] = artist
    }

    // Collect unique recently played artists in recency order
    val seenArtistKeys = HashSet<String>()
    val recentArtists = mutableListOf<Artist>()
    for (song in recentlyPlayedSongs) {
        val ownerName = ArtistParser.resolveSongOwner(song, albumOwners[song.album])
        if (ArtistParser.isGenericArtistName(ownerName)) continue
        val key = ArtistParser.canonicalArtistKey(ownerName)
        if (key.isNotEmpty() && seenArtistKeys.add(key)) {
            val artistObj = catalogByKey[key] ?: Artist(
                name = ownerName,
                songCount = 1,
                albumId = song.albumId
            )
            recentArtists.add(artistObj)
        }
    }

    val result = ArrayList<RecentCarouselItem>(maxItems)
    var songIdx = 0
    var artistIdx = 0
    val targetSongsPerCol = (rowsPerColumn - 1).coerceAtLeast(1)

    // Interleave up to 3 recent songs + 1 recent artist per column
    while (result.size < maxItems && (songIdx < recentlyPlayedSongs.size || artistIdx < recentArtists.size)) {
        val addedBeforeCol = result.size
        var colSongs = 0
        while (colSongs < targetSongsPerCol && songIdx < recentlyPlayedSongs.size && result.size < maxItems) {
            result.add(RecentCarouselItem.SongEntry(recentlyPlayedSongs[songIdx++]))
            colSongs++
        }
        if (artistIdx < recentArtists.size && result.size < maxItems) {
            result.add(RecentCarouselItem.ArtistEntry(recentArtists[artistIdx++]))
        }
        // If no artist left to complete the row, top up with another song
        if (result.size - addedBeforeCol < rowsPerColumn && songIdx < recentlyPlayedSongs.size && result.size < maxItems) {
            result.add(RecentCarouselItem.SongEntry(recentlyPlayedSongs[songIdx++]))
        }
    }

    return result
}

@Composable
fun RecentMixedCarouselSection(
    items: List<RecentCarouselItem>,
    recentSongs: List<Song>,
    onShowAllClick: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onArtistClick: (String) -> Unit
) {
    val columns = remember(items) { items.chunked(4).take(4) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recientes",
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

        Spacer(modifier = Modifier.height(6.dp))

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
                    text = "Reproduce tus canciones favoritas para ver aquí tus canciones y artistas recientes.",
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
                    key = { colIndex, col ->
                        val firstKey = when (val first = col.firstOrNull()) {
                            is RecentCarouselItem.SongEntry -> "s_${first.song.id}"
                            is RecentCarouselItem.ArtistEntry -> "a_${first.artist.name}"
                            null -> "empty"
                        }
                        "recent_col_${colIndex}_$firstKey"
                    }
                ) { _, columnItems ->
                    Column(
                        modifier = Modifier.width(304.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        columnItems.forEach { entry ->
                            when (entry) {
                                is RecentCarouselItem.SongEntry -> {
                                    RecentSongCarouselRow(
                                        song = entry.song,
                                        onClick = { onSongClick(entry.song, recentSongs) }
                                    )
                                }
                                is RecentCarouselItem.ArtistEntry -> {
                                    RecentArtistCarouselRow(
                                        artist = entry.artist,
                                        onClick = { onArtistClick(entry.artist.name) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun RecentSongCarouselRow(
    song: Song,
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
    }
}

@Composable
private fun RecentArtistCarouselRow(
    artist: Artist,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val artRequest = remember(artist.name, artist.albumId) {
        ImageRequest.Builder(context)
            .data(artist.getArtModel(context))
            .size(160, 160)
            .crossfade(true)
            .build()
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
                .clip(CircleShape)
                .background(Color.DarkGray),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = artRequest,
                contentDescription = artist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Artista",
                color = MutedGray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(20.dp)
        )
    }
}
