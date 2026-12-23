package com.jecfalo.music.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jecfalo.music.library.LibraryViewModel
import com.jecfalo.music.library.model.Song
import com.jecfalo.music.lyrics.LrcApiClient
import com.jecfalo.music.lyrics.LyricsRepository
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.DividerGray
import com.jecfalo.music.theme.MutedGray
import com.jecfalo.music.theme.SearchBarBg
import com.jecfalo.music.theme.TrueBlack
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsManagerScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember { LyricsRepository(context) }
    val coroutineScope = rememberCoroutineScope()

    val songs by viewModel.allLibrarySongs.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var selectedSong by remember { mutableStateOf<Song?>(null) }
    var refreshCounter by remember { mutableIntStateOf(0) }
    var syncingSongId by remember { mutableStateOf<Long?>(null) }

    BackHandler(enabled = selectedSong != null) {
        selectedSong = null
    }

    val currentSong = selectedSong
    if (currentSong != null) {
        var editorText by remember(currentSong.id) { mutableStateOf("") }
        var isLoadingEditor by remember(currentSong.id) { mutableStateOf(true) }
        var isFetchingLrclib by remember(currentSong.id) { mutableStateOf(false) }

        LaunchedEffect(currentSong.id) {
            isLoadingEditor = true
            editorText = repository.getLyrics(currentSong.id) ?: ""
            isLoadingEditor = false
        }

        Scaffold(
            containerColor = TrueBlack,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = currentSong.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { selectedSong = null }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Volver"
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    repository.deleteLyrics(currentSong.id)
                                    editorText = ""
                                    refreshCounter++
                                    Toast.makeText(context, "Letra eliminada", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Eliminar letra",
                                tint = Color(0xFFFF6B6B)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = TrueBlack,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White
                    )
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TrueBlack)
                    .padding(padding)
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "${currentSong.artist} • ${currentSong.album}",
                    color = MutedGray,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Proveedor: LRCLIB (Código Abierto)",
                    color = MutedGray,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isFetchingLrclib) return@OutlinedButton
                            coroutineScope.launch {
                                isFetchingLrclib = true
                                val fetched = LrcApiClient.fetchBestLyrics(
                                    currentSong.title,
                                    currentSong.artist,
                                    currentSong.album
                                )
                                if (fetched != null) {
                                    editorText = fetched
                                    Toast.makeText(context, "Letra encontrada en LRCLIB", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "No se encontró letra en LRCLIB", Toast.LENGTH_SHORT).show()
                                }
                                isFetchingLrclib = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF48484A)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        if (isFetchingLrclib) {
                            CircularProgressIndicator(
                                color = AuraYellow,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Buscar en LRCLIB", maxLines = 1)
                    }

                    Button(
                        onClick = {
                            coroutineScope.launch {
                                if (editorText.isBlank()) {
                                    repository.deleteLyrics(currentSong.id)
                                    Toast.makeText(context, "Letra eliminada", Toast.LENGTH_SHORT).show()
                                } else {
                                    repository.saveLyrics(currentSong.id, editorText)
                                    Toast.makeText(context, "Letra guardada", Toast.LENGTH_SHORT).show()
                                }
                                refreshCounter++
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuraYellow,
                            contentColor = TrueBlack
                        )
                    ) {
                        Text("Guardar", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isLoadingEditor) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AuraYellow)
                    }
                } else {
                    OutlinedTextField(
                        value = editorText,
                        onValueChange = { editorText = it },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        placeholder = {
                            Text(
                                "[00:12.00] Escribe o pega la letra en formato .lrc o texto plano...",
                                color = MutedGray
                            )
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = SearchBarBg,
                            unfocusedContainerColor = SearchBarBg,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedIndicatorColor = AuraYellow,
                            unfocusedIndicatorColor = DividerGray
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }
        return
    }

    val filteredSongs = remember(songs, searchQuery) {
        if (searchQuery.isBlank()) {
            songs
        } else {
            songs.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.artist.contains(searchQuery, ignoreCase = true) ||
                    it.album.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    Scaffold(
        containerColor = TrueBlack,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Gestor y Editor de Letras",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Atrás"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TrueBlack,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TrueBlack)
                .padding(padding)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                placeholder = { Text("Buscar canción o artista...", color = MutedGray) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Buscar",
                        tint = MutedGray
                    )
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

            if (filteredSongs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No se encontraron canciones.", color = MutedGray)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(items = filteredSongs, key = { it.id }) { song ->
                        val hasLyrics = remember(song.id, refreshCounter) {
                            repository.hasLyrics(song.id)
                        }
                        val isRowSyncing = syncingSongId == song.id

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedSong = song }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = song.title,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${song.artist} • ${song.album}",
                                    color = MutedGray,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (hasLyrics) AuraYellow.copy(alpha = 0.16f)
                                        else Color(0xFF232124)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (hasLyrics) "Con letra" else "Sin letra",
                                    color = if (hasLyrics) AuraYellow else MutedGray,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            IconButton(
                                onClick = {
                                    if (syncingSongId != null) return@IconButton
                                    coroutineScope.launch {
                                        syncingSongId = song.id
                                        val fetched = LrcApiClient.fetchBestLyrics(
                                            song.title,
                                            song.artist,
                                            song.album
                                        )
                                        if (fetched != null) {
                                            repository.saveLyrics(song.id, fetched)
                                            refreshCounter++
                                            Toast.makeText(context, "Letra guardada", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "No se encontró letra", Toast.LENGTH_SHORT).show()
                                        }
                                        syncingSongId = null
                                    }
                                }
                            ) {
                                if (isRowSyncing) {
                                    CircularProgressIndicator(
                                        color = AuraYellow,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Sync,
                                        contentDescription = "Sincronizar con LRCLIB",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            color = DividerGray,
                            thickness = 0.7.dp,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                    }
                }
            }
        }
    }
}
