package id.nulis

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

// "Kaca" tanpa blur: di belakang bar/panel/rail hanya ada gradasi halus (diburamkan pun tampak sama), dan di belakang pil
// ada kanvas tinta yang tidak boleh disalin tiap frame.

/** Latar aplikasi: gradasi lembut yang terlihat menembus permukaan kaca. */
@Composable
fun Modifier.backdrop(): Modifier {
    val c = MaterialTheme.colorScheme
    val tinted = c.primary.copy(alpha = 0.16f).compositeOver(c.background)
    return background(Brush.linearGradient(listOf(tinted, c.background, tinted)))
}

/** Isi memudar masuk tiap [key] berganti, tanpa menyusun isi lama dua kali (posisi seret-lepas tetap tunggal). */
@Composable
fun Modifier.fadeInOn(key: Any?): Modifier {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(key) { alpha.snapTo(0f); alpha.animateTo(1f, tween(220)) }
    return graphicsLayer { this.alpha = alpha.value }
}

/** Permukaan kaca: tint tipis dan tepi terang di atas. */
@Composable
fun Modifier.glass(shape: Shape = RectangleShape): Modifier {
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < 0.5f
    return background(Color.White.copy(alpha = if (dark) 0.07f else 0.55f), shape)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.3f else 0.9f), c.outline.copy(alpha = 0.2f))), shape)
}
