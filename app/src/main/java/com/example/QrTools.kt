package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview as CameraPreview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.*
import com.google.zxing.*
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Arrays
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun QrCodeDisplay(text: String, sizeDp: Dp = 200.dp) {
    var matrixResult by remember(text) { mutableStateOf<kotlin.Result<BitMatrix>?>(null) }
    LaunchedEffect(text) {
        matrixResult = withContext(Dispatchers.Default) {
            try {
                require(text.length <= 2_953)
                val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 4)
                kotlin.Result.success(MultiFormatWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints))
            } catch (e: WriterException) {
                kotlin.Result.failure(e)
            } catch (e: IllegalArgumentException) {
                kotlin.Result.failure(e)
            }
        }
    }

    val matrix = matrixResult?.getOrNull()
    if (matrix != null) {
        Canvas(
            modifier = Modifier
                .size(sizeDp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(12.dp)
        ) {
            val available = size.minDimension / matrix.width
            val cell = if (available >= 1f) available.toInt().toFloat() else available
            val left = ((size.width - cell * matrix.width) / 2).toInt()
            val top = ((size.height - cell * matrix.height) / 2).toInt()
            for (y in 0 until matrix.height) {
                var x = 0
                while (x < matrix.width) {
                    if (!matrix[x, y]) {
                        x++
                        continue
                    }
                    val start = x
                    while (x < matrix.width && matrix[x, y]) x++
                    drawRect(Color.Black, Offset(left + start * cell, top + y * cell), Size((x - start) * cell, cell))
                }
            }
        }
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp)
                .clip(RoundedCornerShape(12.dp))
                .background(CosmicSurface),
            contentAlignment = Alignment.Center
        ) {
            if (matrixResult == null) {
                CircularProgressIndicator(color = TechCyan)
            } else {
                Text("Too much text for a QR code. Save an encrypted file instead.", color = SoftText, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

// --- QR PREVIEW DIALOG OVERLAY ---

@Composable
fun QrCodeDialog(text: String, onDismiss: () -> Unit) {
    val public = text.startsWith(CipherShieldEngine.PUBLIC)
    GlassDialog(if (public) "Public key" else "Encrypted message", onDismiss) {
        Hint(if (public) "Have the sender compare the fingerprint with you before encrypting."
            else "Scan this code in CipherShield 4 to open the message.")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            QrCodeDisplay(text, 276.dp)
        }
    }
}

// --- CAMERA QR SCANNING MODAL ---

@Composable
fun CameraScanOverlay(
    onQrCodeScanned: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { cameraGranted = it },
    )

    LaunchedEffect(Unit) {
        if (!cameraGranted) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (cameraGranted) {
            CameraScanScreen(onQrCodeScanned = onQrCodeScanned, onUnavailable = {
                Toast.makeText(context, "Camera unavailable. Import a QR image from the gallery.", Toast.LENGTH_LONG).show()
                onClose()
            })
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.Camera, contentDescription = "No Camera", tint = ScannerPurple, modifier = Modifier.size(64.dp))
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Camera access required",
                    color = WhiteText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "QR codes are read on this device. Allow camera access to scan, or go back and choose a QR photo.",
                    color = SoftText,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = TechCyan, contentColor = CosmicBackground)
                ) {
                    Text("Allow camera", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(onClick = onClose) {
                    Text("Cancel", color = SoftText)
                }
            }
        }

        // Close Floating Button
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape)
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Close scanner", tint = Color.White)
        }
    }
}

@Composable
fun CameraScanScreen(
    onQrCodeScanned: (String) -> Unit,
    onUnavailable: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val isDisposed = remember { AtomicBoolean(false) }

    DisposableEffect(cameraProviderFuture, analysisExecutor, isDisposed) {
        onDispose {
            isDisposed.set(true)
            if (cameraProviderFuture.isDone) {
                runCatching { cameraProviderFuture.get().unbindAll() }
            }
            analysisExecutor.shutdownNow()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val mainExecutor = ContextCompat.getMainExecutor(ctx)
                cameraProviderFuture.addListener({
                    if (isDisposed.get()) return@addListener
                    val cameraProvider = try {
                        cameraProviderFuture.get()
                    } catch (e: Exception) {
                        onUnavailable()
                        if (BuildConfig.DEBUG) Log.e("CipherShieldCamera", "Camera provider failure", e)
                        return@addListener
                    }
                    val preview = CameraPreview.Builder().build().apply {
                        setSurfaceProvider(previewView.surfaceProvider)
                    }

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(analysisExecutor, QrCodeAnalyzer { text ->
                                if (!isDisposed.get() && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                    cameraProvider.unbindAll()
                                    onQrCodeScanned(text)
                                    true
                                } else false
                            })
                        }

                    try {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalysis
                        )
                    } catch (e: Exception) {
                        onUnavailable()
                        if (BuildConfig.DEBUG) Log.e("CipherShieldCamera", "Camera binding failure", e)
                    }
                }, mainExecutor)
                previewView
            },
            modifier = Modifier.fillMaxSize()
        )

        // Overlay framing guide
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val frameSize = size.minDimension * 0.6f
            val left = (w - frameSize) / 2f
            val top = (h - frameSize) / 2f

            // Draw dimmed outer bounds
            drawRect(
                color = Color.Black.copy(alpha = 0.5f),
                topLeft = Offset(0f, 0f),
                size = Size(w, top)
            )
            drawRect(
                color = Color.Black.copy(alpha = 0.5f),
                topLeft = Offset(0f, top + frameSize),
                size = Size(w, h - top - frameSize)
            )
            drawRect(
                color = Color.Black.copy(alpha = 0.5f),
                topLeft = Offset(0f, top),
                size = Size(left, frameSize)
            )
            drawRect(
                color = Color.Black.copy(alpha = 0.5f),
                topLeft = Offset(left + frameSize, top),
                size = Size(w - left - frameSize, frameSize)
            )

            // Draw bright scan box corners (Tech Cyan)
            val cornerLen = 30f
            val strokeW = 6f

            // Top-Left
            drawLine(Color(0xFF22D3EE), Offset(left, top), Offset(left + cornerLen, top), strokeWidth = strokeW)
            drawLine(Color(0xFF22D3EE), Offset(left, top), Offset(left, top + cornerLen), strokeWidth = strokeW)

            // Top-Right
            drawLine(Color(0xFF22D3EE), Offset(left + frameSize, top), Offset(left + frameSize - cornerLen, top), strokeWidth = strokeW)
            drawLine(Color(0xFF22D3EE), Offset(left + frameSize, top), Offset(left + frameSize, top + cornerLen), strokeWidth = strokeW)

            // Bottom-Left
            drawLine(Color(0xFF22D3EE), Offset(left, top + frameSize), Offset(left + cornerLen, top + frameSize), strokeWidth = strokeW)
            drawLine(Color(0xFF22D3EE), Offset(left, top + frameSize), Offset(left, top + frameSize - cornerLen), strokeWidth = strokeW)

            // Bottom-Right
            drawLine(Color(0xFF22D3EE), Offset(left + frameSize, top + frameSize), Offset(left + frameSize - cornerLen, top + frameSize), strokeWidth = strokeW)
            drawLine(Color(0xFF22D3EE), Offset(left + frameSize, top + frameSize), Offset(left + frameSize, top + frameSize - cornerLen), strokeWidth = strokeW)
        }

        Text(
            text = "Center the QR code inside the frame",
            color = TechCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp)
                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

// Multi-pass ZXing QR Decoder for dense, complex, inverted, or low-contrast QR codes
fun decodeLuminanceSource(source: LuminanceSource, reader: MultiFormatReader): Result? {
    // Pass 1: Standard Hybrid Binarizer
    try {
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val res = reader.decodeWithState(bitmap)
        if (res != null) return res
    } catch (_: Exception) {} finally {
        reader.reset()
    }

    // Pass 2: Global Histogram Binarizer (better for high-density pixels / uneven contrast)
    try {
        val bitmap = BinaryBitmap(GlobalHistogramBinarizer(source))
        val res = reader.decodeWithState(bitmap)
        if (res != null) return res
    } catch (_: Exception) {} finally {
        reader.reset()
    }

    // Pass 3: Inverted Hybrid Binarizer (for dark mode or inverted QR codes)
    try {
        val invertedSource = source.invert()
        val bitmap = BinaryBitmap(HybridBinarizer(invertedSource))
        val res = reader.decodeWithState(bitmap)
        if (res != null) return res
    } catch (_: Exception) {} finally {
        reader.reset()
    }

    // Pass 4: Inverted Global Histogram Binarizer
    try {
        val invertedSource = source.invert()
        val bitmap = BinaryBitmap(GlobalHistogramBinarizer(invertedSource))
        val res = reader.decodeWithState(bitmap)
        if (res != null) return res
    } catch (_: Exception) {} finally {
        reader.reset()
    }

    return null
}

// Custom ZXing Image Frame Analyzer
class QrCodeAnalyzer(private val onQrCodeScanned: (String) -> Boolean) : ImageAnalysis.Analyzer {
    private val delivered = AtomicBoolean(false)
    private var frame = ByteArray(0)
    private val reader = MultiFormatReader().apply {
        val hints = mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.CHARACTER_SET to "UTF-8"
        )
        setHints(hints)
    }

    override fun analyze(image: ImageProxy) {
        try {
            if (delivered.get()) return
            val width = image.width
            val height = image.height
            require(width in 1..8_192 && height in 1..8_192) { "Unsupported camera frame size" }
            val plane = image.planes[0]
            val buffer = plane.buffer.duplicate()
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val basePosition = buffer.position()
            val length = Math.multiplyExact(width, height)
            require(length <= 8_388_608)
            if (frame.size != length) frame = ByteArray(length)
            val data = frame
            if (pixelStride == 1) {
                for (row in 0 until height) {
                    val rowStart = basePosition + row * rowStride
                    require(rowStart >= basePosition && rowStart + width <= buffer.limit()) { "Malformed camera plane" }
                    buffer.position(rowStart)
                    buffer.get(data, row * width, width)
                }
            } else {
                for (row in 0 until height) {
                    val rowStart = basePosition + row * rowStride
                    val rowEnd = rowStart + (width - 1) * pixelStride
                    require(rowStart >= basePosition && rowEnd < buffer.limit()) { "Malformed camera plane" }
                    for (column in 0 until width) {
                        data[row * width + column] = buffer.get(rowStart + column * pixelStride)
                    }
                }
            }

            val source = PlanarYUVLuminanceSource(
                data, width, height, 0, 0, width, height, false
            )

            val result = decodeLuminanceSource(source, reader)

            if (result != null && delivered.compareAndSet(false, true)) {
                Handler(Looper.getMainLooper()).post {
                    if (!onQrCodeScanned(result.text)) delivered.set(false)
                }
            }
        } catch (_: Exception) {
            // Invalid or undecodable frames are expected while the camera is moving.
        } finally {
            frame.fill(0)
            image.close()
        }
    }
}

// --- OFFLINE GALLERY DECODE HELPER ---

fun decodeUriToQr(context: Context, uri: Uri): String? {
    return try {
        val maxDim = 1200
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri) ?: return null
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth > 50_000 || bounds.outHeight > 50_000
        ) return null

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= maxDim || bounds.outHeight / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        var bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null

        if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val scale = maxDim.toFloat() / Math.max(bitmap.width, bitmap.height)
            val scaled = bitmap.scale(
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }

        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.recycle()

        val source = RGBLuminanceSource(width, height, pixels)
        val reader = MultiFormatReader().apply {
            val hints = mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8"
            )
            setHints(hints)
        }
        val result = decodeLuminanceSource(source, reader)
        result?.text
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

internal fun readBoundedUtf8Text(context: Context, uri: Uri, maximumBytes: Int = CipherShieldEngine.MAX_PLAINTEXT_BYTES): Pair<String, Int> {
    require(maximumBytes >= 0)
    var bytes = ByteArray(minOf(8192, maximumBytes.coerceAtLeast(1)))
    return try {
        val size = context.contentResolver.openInputStream(uri)?.use { input ->
            var total = 0
            while (true) {
                if (total == bytes.size) {
                    val next = input.read()
                    if (next < 0) break
                    require(total < maximumBytes) { "File is too large" }
                    val capacity = minOf(maximumBytes.toLong(), bytes.size * 2L).toInt()
                    val grown = bytes.copyOf(capacity)
                    bytes.fill(0)
                    bytes = grown
                    bytes[total++] = next.toByte()
                    continue
                }
                val read = input.read(bytes, total, bytes.size - total)
                if (read < 0) break
                if (read == 0) {
                    val single = input.read()
                    if (single < 0) break
                    bytes[total++] = single.toByte()
                } else {
                    total += read
                }
            }
            require(total <= maximumBytes) { "File is too large" }
            total
        } ?: throw IllegalArgumentException("File could not be opened")

        val characters = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, 0, size))
        try {
            characters.toString() to size
        } finally {
            if (characters.hasArray()) Arrays.fill(characters.array(), '\u0000')
        }
    } finally {
        Arrays.fill(bytes, 0.toByte())
    }
}
