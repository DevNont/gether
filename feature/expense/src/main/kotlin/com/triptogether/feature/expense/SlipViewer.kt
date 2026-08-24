@file:Suppress("MatchingDeclarationName")

package com.triptogether.feature.expense

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage

/**
 * Zoom/pan viewer for a slip photo. [model] is whatever Coil accepts — a String URL for a slip
 * in Storage, a ByteBuffer for one still staged in the editor.
 */
@Composable
internal fun SlipViewerDialog(
    model: Any,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offsetX by remember { mutableFloatStateOf(0f) }
        var offsetY by remember { mutableFloatStateOf(0f) }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                            offsetX += pan.x
                            offsetY += pan.y
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier =
                    Modifier
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY,
                        ),
            )
        }
    }
}

private const val MAX_ZOOM = 5f
