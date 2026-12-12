package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue

@Composable
fun JarvisOrb(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "jarvisOrb")
    val angleOne by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ringOne",
    )
    val angleTwo by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ringTwo",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(144.dp),
    ) {
        Canvas(modifier = Modifier.size(144.dp)) {
            val center = this.center
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CyanAccent.copy(alpha = 0.24f),
                        ElectricBlue.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = size.minDimension * 0.5f,
                ),
                radius = size.minDimension * 0.5f,
            )

            rotate(degrees = angleOne, pivot = center) {
                drawOval(
                    color = CyanAccent.copy(alpha = 0.35f),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
            rotate(degrees = angleTwo, pivot = center) {
                drawCircle(
                    color = ElectricBlue.copy(alpha = 0.4f),
                    radius = size.minDimension * 0.42f,
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }
        }

        Image(
            painter = painterResource(id = R.drawable.img_jarvis_orb_1797089206539),
            contentDescription = "Orbe JARVIS",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(90.dp)
                .clip(CircleShape)
                .border(1.5.dp, CyanAccent.copy(alpha = 0.55f), CircleShape),
        )
    }
}
