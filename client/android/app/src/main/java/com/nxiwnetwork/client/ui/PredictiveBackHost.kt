package com.nxiwnetwork.client.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun <T : Any> PredictiveBackHost(
    screen: T,
    root: T,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    var front by remember { mutableStateOf(if (screen != root) screen else null) }
    val slide = remember { Animatable(0f) }
    val gesture = remember { Animatable(0f) }
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val scope = rememberCoroutineScope()
    val motion = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.0004f)

    LaunchedEffect(screen) {
        if (screen != root) {
            if (front == null) {
                slide.snapTo(1f)
                gesture.snapTo(0f)
            }
            front = screen
            coroutineScope {
                launch { gesture.animateTo(0f, motion) }
                slide.animateTo(0f, motion)
            }
        } else if (front != null) {
            slide.animateTo(1f, motion)
            front = null
            gesture.snapTo(0f)
            slide.snapTo(0f)
        }
    }

    PredictiveBackHandler(enabled = screen != root) { events ->
        try {
            events.collect { event ->
                edge = event.swipeEdge
                gesture.snapTo(event.progress)
            }
            onBack()
        } catch (e: CancellationException) {
            scope.launch { gesture.animateTo(0f, motion) }
            throw e
        }
    }

    Box(modifier.fillMaxSize().clipToBounds()) {
        val current = front
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (current != null) {
                        translationX = -size.width * 0.15f * (1f - slide.value) * (1f - gesture.value)
                    }
                }
        ) {
            content(root)
        }
        if (current != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - slide.value) * (1f - gesture.value * 0.6f) }
                    .background(Color.Black.copy(alpha = 0.4f))
            )
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val g = gesture.value
                        val scale = 1f - 0.1f * g
                        scaleX = scale
                        scaleY = scale
                        val shift = (size.width / 20f - 8.dp.toPx()).coerceAtLeast(0f) * g
                        translationX = (if (edge == BackEventCompat.EDGE_RIGHT) -shift else shift) + size.width * slide.value
                        shape = RoundedCornerShape(28.dp.toPx() * g)
                        clip = g > 0f
                    }
            ) {
                key(current) { content(current) }
            }
        }
    }
}
