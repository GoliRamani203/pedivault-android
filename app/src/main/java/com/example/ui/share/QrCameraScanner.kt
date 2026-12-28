package com.example.ui.share

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.security.SecurityLogger
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrCameraScannerView(
    isScanningPaused: Boolean,
    onQrScanned: (String) -> Unit,
    onSwitchToOtp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    if (!hasCameraPermission) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = "Camera permission needed",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Allow camera access to scan the parent's rotating QR code, or switch to the standalone One-Time Code mode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("grant_camera_permission_button"),
                ) {
                    Text("Allow Camera Access")
                }
                OutlinedButton(
                    onClick = onSwitchToOtp,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("scanner_fallback_otp_button"),
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Enter OTP Instead")
                }
            }
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanDispatched = remember { AtomicBoolean(false) }

    // Allow re-scanning when parent retries or error clears.
    DisposableEffect(isScanningPaused) {
        if (!isScanningPaused) {
            scanDispatched.set(false)
        }
        onDispose {}
    }

    val accentColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(22.dp))
            .testTag("qr_camera_preview"),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener(
                    {
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val reader = MultiFormatReader().apply {
                                setHints(
                                    mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
                                )
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { imageAnalysis ->
                                    imageAnalysis.setAnalyzer(cameraExecutor) { proxy ->
                                        decodeQrFrame(proxy, reader) { decoded ->
                                            if (!isScanningPaused && scanDispatched.compareAndSet(false, true)) {
                                                previewView.post { onQrScanned(decoded) }
                                            }
                                        }
                                    }
                                }

                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                        } catch (_: Exception) {
                            SecurityLogger.warn("QR", "CameraX preview unavailable on this device")
                        }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )
                previewView
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle viewfinder overlay with crisp rounded corner brackets
        Canvas(modifier = Modifier.fillMaxSize()) {
            val boxSide = size.minDimension * 0.68f
            val left = (size.width - boxSide) / 2f
            val top = (size.height - boxSide) / 2f
            val corner = boxSide * 0.16f
            val stroke = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)

            // Dim outside border subtly
            drawRect(color = Color.Black.copy(alpha = 0.25f), topLeft = Offset.Zero, size = Size(size.width, top))
            drawRect(color = Color.Black.copy(alpha = 0.25f), topLeft = Offset(0f, top + boxSide), size = Size(size.width, size.height - (top + boxSide)))
            drawRect(color = Color.Black.copy(alpha = 0.25f), topLeft = Offset(0f, top), size = Size(left, boxSide))
            drawRect(color = Color.Black.copy(alpha = 0.25f), topLeft = Offset(left + boxSide, top), size = Size(size.width - (left + boxSide), boxSide))

            // 4 corner brackets
            val c = Color.White
            // Top-left
            drawLine(c, Offset(left, top + corner), Offset(left, top), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(c, Offset(left, top), Offset(left + corner, top), strokeWidth = stroke.width, cap = StrokeCap.Round)
            // Top-right
            drawLine(c, Offset(left + boxSide - corner, top), Offset(left + boxSide, top), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(c, Offset(left + boxSide, top), Offset(left + boxSide, top + corner), strokeWidth = stroke.width, cap = StrokeCap.Round)
            // Bottom-left
            drawLine(c, Offset(left, top + boxSide - corner), Offset(left, top + boxSide), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(c, Offset(left, top + boxSide), Offset(left + corner, top + boxSide), strokeWidth = stroke.width, cap = StrokeCap.Round)
            // Bottom-right
            drawLine(c, Offset(left + boxSide - corner, top + boxSide), Offset(left + boxSide, top + boxSide), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(c, Offset(left + boxSide, top + boxSide - corner), Offset(left + boxSide, top + boxSide), strokeWidth = stroke.width, cap = StrokeCap.Round)
            // Thin accent inner guide line
            drawRect(
                color = accentColor.copy(alpha = 0.6f),
                topLeft = Offset(left, top),
                size = Size(boxSide, boxSide),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
                // Ignored if camera provider never initialized
            }
            cameraExecutor.shutdown()
        }
    }
}

private fun decodeQrFrame(
    proxy: ImageProxy,
    reader: MultiFormatReader,
    onDecoded: (String) -> Unit,
) {
    try {
        val plane = proxy.planes.firstOrNull() ?: return
        val buffer = plane.buffer
        val data = ByteArray(buffer.remaining())
        buffer.get(data)
        val source = PlanarYUVLuminanceSource(
            data,
            proxy.width,
            proxy.height,
            0,
            0,
            proxy.width,
            proxy.height,
            false,
        )
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val result = reader.decodeWithState(bitmap)
        if (!result.text.isNullOrBlank()) {
            onDecoded(result.text)
        }
    } catch (_: NotFoundException) {
        // Expected on frames without a QR code
    } catch (_: Exception) {
        // Ignore transient decode errors without logging frame data
    } finally {
        reader.reset()
        proxy.close()
    }
}
