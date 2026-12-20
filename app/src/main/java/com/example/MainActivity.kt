package com.example

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.CipherShieldEngine as Engine
import com.example.ui.theme.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                window.setHideOverlayWindows(true)
            } catch (_: SecurityException) {
                Toast.makeText(this, "Android blocked overlay protection on this device.", Toast.LENGTH_LONG).show()
            }
        }
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = CosmicBackground,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0)
                ) { innerPadding ->
                    CipherShieldApp(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private const val CLIP_COPY_ID = "com.sonix21.ciphershield.COPY_ID"


@Composable
fun CipherShieldApp(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboardManager = remember { context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    val coroutineScope = rememberCoroutineScope()


    fun copySecurely(label: String, text: String, isSensitive: Boolean) {
        val clipData = ClipData.newPlainText(label, text)
        val copyId = if (isSensitive) UUID.randomUUID().toString() else null
        if (copyId != null) {
            clipData.description.extras = PersistableBundle().apply {
                // Documented literal keeps this rendering hint safe on API 24-32 too.
                putBoolean("android.content.extra.IS_SENSITIVE", true)
                putString(CLIP_COPY_ID, copyId)
            }
        }
        try {
            clipboardManager.setPrimaryClip(clipData)
        } catch (_: RuntimeException) {
            Toast.makeText(context, "Clipboard unavailable or text too large. Use Save file instead.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(context, "$label copied to clipboard", Toast.LENGTH_SHORT).show()
        if (copyId != null) {
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    val currentId = clipboardManager.primaryClipDescription?.extras?.getString(CLIP_COPY_ID)
                    if (currentId == copyId) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            clipboardManager.clearPrimaryClip()
                        } else {
                            clipboardManager.setPrimaryClip(ClipData.newPlainText("Cleared", ""))
                        }
                    }
                } catch (_: RuntimeException) {
                    // Clipboard access may be denied while the app is in the background.
                }
            }, 60_000)
        }
    }

    fun openPicker(launch: () -> Unit) {
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No compatible picker is available on this device", Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, "Android denied access to the picker", Toast.LENGTH_LONG).show()
        }
    }

    // Explicit export holds only the selected output while Android's file picker is open.
    var pendingExport by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val output = pendingExport
        pendingExport = null
        if (uri != null && output != null) coroutineScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(output) }
                        ?: error("Destination unavailable")
                }.isSuccess
            }
            Toast.makeText(context, if (saved) "File saved" else "Could not save file; destination may be incomplete", Toast.LENGTH_LONG).show()
        } else if (uri != null) {
            Toast.makeText(context, "Export was interrupted. The selected file may be empty; please try again.", Toast.LENGTH_LONG).show()
        }
    }
    fun launchExport(text: String, filename: String) {
        if (pendingExport != null) return
        pendingExport = text
        try {
            exportLauncher.launch(filename)
        } catch (_: RuntimeException) {
            pendingExport = null
            Toast.makeText(context, "No file picker is available on this device", Toast.LENGTH_LONG).show()
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session = remember(lifecycle) { Session(context.applicationContext, lifecycle, coroutineScope) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) session.clear()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            session.clear()
        }
    }
    LaunchedEffect(session.expires) {
        val deadline = session.expires
        if (deadline != 0L) {
            kotlinx.coroutines.delay((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            if (session.expires == deadline) session.clearResult()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) session.runTask("No readable QR code found in this image.", {
            requireNotNull(decodeUriToQr(context, uri))
        }) { session.load(it) }
    }
    var restoring by remember { mutableStateOf(false) }
    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val restoringKey = restoring
        restoring = false
        if (uri != null) session.runTask(if (restoringKey) "Choose a CipherShield 4 encrypted private backup." else "Choose UTF-8 text up to 5 MiB or a CipherShield 4 file.", {
            val (text, size) = readBoundedUtf8Text(context, uri, Engine.MAX_ENCODED_PAYLOAD_CHARS)
            require(size <= Engine.MAX_PLAINTEXT_BYTES || Engine.prefix(text) in listOf(Engine.PASSWORD, Engine.RECIPIENT))
            require(text.isNotEmpty())
            if (restoringKey) require(Engine.prefix(text) == Engine.BACKUP && text.trim().length >= 149)
            text
        }) { session.load(it, imported = true) }
    }
    fun paste() {
        val text = try {
            clipboardManager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        } catch (_: RuntimeException) {
            null
        }
        if (text.isNullOrEmpty()) session.error = "No text available on the clipboard."
        else session.load(text)
    }
    val actions = EditorActions(
        paste = ::paste,
        scan = { session.scanning = true },
        photo = { openPicker { gallery.launch("image/*") } },
        file = { openPicker {
            restoring = false
            document.launch(arrayOf("*/*"))
        } },
        restore = { openPicker {
            restoring = true
            document.launch(arrayOf("*/*"))
        } },
        copy = ::copySecurely,
        save = ::launchExport
    )

    if (session.scanning) {
        CameraScanOverlay(onQrCodeScanned = {
            session.scanning = false
            session.load(it)
        }, onClose = { session.scanning = false })
        return
    }

    GlassWindow(modifier, session.tab, session::navigate, session.output.isNotEmpty()) {
        if (session.tab == ShieldTab.ABOUT) AboutScreen()
        else Editor(session, actions)
    }
    if (session.qr.isNotEmpty()) QrCodeDialog(session.qr) { session.qr = "" }
    if (session.confirmSave && session.output.isNotEmpty()) {
        GlassDialog("Save decrypted text?", { session.confirmSave = false }) {
            Text("This creates a permanent, unencrypted file. The text stays in memory while you choose a destination. A cloud provider may upload it.")
            GlassButton("Save plaintext", tint = AmberAccent) {
                session.confirmSave = false
                if (session.expires > SystemClock.elapsedRealtime()) {
                    launchExport(session.output, "ciphershield-decrypted.txt")
                }
            }
        }
    }
    session.keyAction?.let { KeyDialog(session, actions, it) }
}
