package dev.vikingsen.runereader.feature.library.impl.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

@Composable
fun CoverArtwork(
    model: Any?,
    title: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallbackFontSize: TextUnit = 42.sp,
) {
    var hasError by remember(model) { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val fallbackInitial = remember(title) {
        title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }

    Box(
        modifier = modifier.drawWithCache {
            val brush = Brush.linearGradient(
                colors = listOf(primary, secondary),
                start = Offset.Zero,
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
            )
            onDrawBehind {
                drawRect(brush)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = fallbackInitial,
            color = Color.White,
            fontSize = fallbackFontSize,
            fontWeight = FontWeight.Bold,
        )

        if (model != null && !hasError) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onState = { state ->
                    if (state is AsyncImagePainter.State.Error) {
                        hasError = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
