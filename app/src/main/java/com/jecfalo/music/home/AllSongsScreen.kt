package com.jecfalo.music.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jecfalo.music.library.AlphabetFastScrollList
import com.jecfalo.music.library.ArtistParser
import com.jecfalo.music.library.SongItem
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.theme.MutedGray
import com.jecfalo.music.theme.SearchBarBg
import com.jecfalo.music.theme.TrueBlack

@Composable
fun AllSongsScreen(
    songs: List<Song>,
    searchQuery: String,
    matchedLyricSnippets: Map<Long, String>,
    isShuffleEnabled: Boolean,
    onSearchQueryChange: (String) -> Unit,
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
                text = "Todas las canciones",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 6.dp),
            placeholder = { Text("Buscar canciones, artistas o letras...", color = MutedGray) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Buscar", tint = MutedGray) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Limpiar búsqueda",
                            tint = MutedGray
                        )
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SearchBarBg,
                unfocusedContainerColor = SearchBarBg,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            shape = RoundedCornerShape(28.dp),
            singleLine = true
        )

        HomePlaybackControlsRow(
            isShuffleEnabled = isShuffleEnabled,
            onPlayClick = onPlayClick,
            onToggleShuffle = onToggleShuffle,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
        )

        if (songs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "No se encontraron canciones.", color = Color.LightGray)
            }
        } else {
            AlphabetFastScrollList(
                items = songs,
                nameExtractor = { it.title },
                keyExtractor = { it.id },
                listState = listState,
                itemContent = { song ->
                    SongItem(
                        song = song,
                        onClick = { onSongSelected(song, songs) },
                        onFavoriteToggle = { onFavoriteToggle(song.id) },
                        onGoToAlbum = { onGoToAlbum(song.album) },
                        onGoToArtist = { onGoToArtist(ArtistParser.resolveSongOwner(song)) },
                        matchedLyricSnippet = matchedLyricSnippets[song.id]
                    )
                }
            )
        }
    }
}
