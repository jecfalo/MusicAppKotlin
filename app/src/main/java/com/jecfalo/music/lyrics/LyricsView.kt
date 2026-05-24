package com.jecfalo.music.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun LyricsView(
    lyrics: List<LyricLine>,
    currentPositionMs: Long
) {
    val listState = rememberLazyListState()

    // Find the currently singing line
    val currentIndex = lyrics.indexOfLast { it.timeMs <= currentPositionMs }.coerceAtLeast(0)

    LaunchedEffect(currentIndex) {
        if (lyrics.isNotEmpty()) {
            listState.animateScrollToItem(currentIndex, scrollOffset = -200)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(lyrics) { index, line ->
            val isCurrent = index == currentIndex
            
            val scale by animateFloatAsState(
                targetValue = if (isCurrent) 1.2f else 1.0f,
                animationSpec = tween(durationMillis = 300)
            )
            
            val alpha by animateFloatAsState(
                targetValue = if (isCurrent) 1.0f else 0.4f,
                animationSpec = tween(durationMillis = 300)
            )

            Text(
                text = line.text,
                color = Color.White,
                fontSize = (18 * scale).sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .alpha(alpha)
            )
        }
    }
}
