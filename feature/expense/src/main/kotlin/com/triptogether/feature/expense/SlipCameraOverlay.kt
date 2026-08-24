@file:Suppress("MatchingDeclarationName")

package com.triptogether.feature.expense

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Full-screen camera for capturing a slip, rendered over the editor rather than as its own
 * destination: a JPEG cannot travel through a navigation result, and staying in the same
 * composition keeps the editor's ViewModel and half-filled form alive.
 *
 * Captures in memory ([ImageCapture.OnImageCapturedCallback]) so there is no FileProvider, no
 * cache-cleanup policy, and no orphan files when the user abandons the bill.
 */
@Composable
internal fun SlipCameraOverlay(
    onCaptured: (bytes: ByteArray, rotationDegrees: Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val imageCapture =
        remember {
            ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
        }
    var failed by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }

    val cameraProvider by produceState<ProcessCameraProvider?>(null) {
        value =
            runCatching { awaitCameraProvider(context) }
                .onFailure { failed = true }
                .getOrNull()
    }

    DisposableEffect(cameraProvider, lifecycleOwner) {
        val provider = cameraProvider
        if (provider != null) {
            val preview =
                Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture,
                )
            }.onFailure { failed = true }
        }
        onDispose { cameraProvider?.unbindAll() }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        IconButton(
            onClick = onClose,
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(8.dp)
                    .testTag("camera_close"),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.expense_editor_camera_close),
                tint = Color.White,
            )
        }
        if (failed) {
            CameraErrorBanner(onClose = onClose, modifier = Modifier.align(Alignment.Center))
        } else {
            ShutterButton(
                enabled = !capturing && cameraProvider != null,
                onClick = {
                    capturing = true
                    imageCapture.capture(
                        context = context,
                        onCaptured = { bytes, rotation ->
                            capturing = false
                            onCaptured(bytes, rotation)
                            onClose()
                        },
                        onError = {
                            capturing = false
                            failed = true
                        },
                    )
                },
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(32.dp)
                        .testTag("camera_shutter"),
            )
        }
    }
}

/**
 * Copies the JPEG out and closes the [ImageProxy] on the callback thread — an ImageProxy must
 * never outlive the callback or be handed to a coroutine.
 */
private fun ImageCapture.capture(
    context: Context,
    onCaptured: (ByteArray, Int) -> Unit,
    onError: () -> Unit,
) = takePicture(
    ContextCompat.getMainExecutor(context),
    object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            val rotation = image.imageInfo.rotationDegrees
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining()).also(buffer::get)
            image.close()
            onCaptured(bytes, rotation)
        }

        override fun onError(exception: ImageCaptureException) {
            onError()
        }
    },
)

/** camera-lifecycle exposes a ListenableFuture; wrapping it avoids a concurrent-futures dep. */
private suspend fun awaitCameraProvider(context: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { continuation ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                runCatching { future.get() }
                    .fold(continuation::resume) { continuation.resumeWithException(it) }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

@Composable
private fun ShutterButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(72.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(64.dp)
                    .background(if (enabled) Color.White else Color.Gray, CircleShape),
        )
    }
}

@Composable
private fun CameraErrorBanner(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.expense_editor_camera_error),
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White,
        )
        Button(onClick = onClose) {
            Text(stringResource(R.string.expense_editor_camera_close))
        }
    }
}
