package com.nxiwnetwork.client.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val SHEET_DRAG_FRACTION = 0.3f

val LocalSheetClose =staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppBottomSheet(
    onDismiss: () -> Unit,
    maxHeightFraction: Float? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val maxHeight = maxHeightFraction?.let { LocalConfiguration.current.screenHeightDp.dp * it }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val scope = rememberCoroutineScope()
    val closeWithAnimation: (() -> Unit) -> Unit = { afterClosed ->
        scope.launch { sheetState.hide() }.invokeOnCompletion { afterClosed() }
    }
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) {
        if (imeVisible && sheetState.currentValue != SheetValue.Expanded) sheetState.expand()
    }
    val backProgress = remember { Animatable(0f) }
    var sheetHeight by remember { mutableFloatStateOf(0f) }
    val scrim = BottomSheetDefaults.ScrimColor
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier
            .onSizeChanged { sheetHeight = it.height.toFloat() }
            .graphicsLayer { translationY = sheetHeight * backProgress.value },
        sheetMaxWidth = Dp.Unspecified,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        scrimColor = scrim.copy(alpha = scrim.alpha * (1f - backProgress.value)),
        contentWindowInsets = { BottomSheetDefaults.windowInsets.union(WindowInsets.ime) },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)
    ) {
        PredictiveBackHandler { events ->
            try {
                events.collect { backProgress.snapTo(it.progress * SHEET_DRAG_FRACTION) }
                backProgress.animateTo(1f, tween(180))
                onDismiss()
            } catch (e: CancellationException) {
                scope.launch { backProgress.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.0004f)) }
                throw e
            }
        }
        val keyboardController = LocalSoftwareKeyboardController.current
        LaunchedEffect(sheetState) {
            snapshotFlow { sheetState.currentValue }.drop(1).collect { current ->
                if (current == SheetValue.PartiallyExpanded) keyboardController?.hide()
            }
        }
        CompositionLocalProvider(LocalSheetClose provides closeWithAnimation) {
            if (maxHeight != null) {
                Column(modifier = Modifier.heightIn(max = maxHeight)) { content() }
            } else {
                content()
            }
        }
    }
}
