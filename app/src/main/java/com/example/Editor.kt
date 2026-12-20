package com.example

import android.os.SystemClock
import androidx.core.net.toUri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.CipherShieldEngine as Engine
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal class EditorActions(
    val paste: () -> Unit,
    val scan: () -> Unit,
    val photo: () -> Unit,
    val file: () -> Unit,
    val restore: () -> Unit,
    val copy: (String, String, Boolean) -> Unit,
    val save: (String, String) -> Unit
)

@Composable
internal fun Editor(session: Session, actions: EditorActions) {
    val encrypt = session.encrypting
    val recipient = session.mode == Mode.RECIPIENT
    val accent = if (encrypt) TechCyan else ScannerPurple
    val result = session.output
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(result.isNotEmpty()) {
        if (result.isNotEmpty()) focus.clearFocus()
    }
    val ready = !session.busy
    GlassSelector(Mode.entries.map { it.label }, session.mode.ordinal, { session.selectMode(Mode.entries[it]) },
        Modifier.fillMaxWidth().height(maxOf(56.dp, with(LocalDensity.current) { 20.sp.toDp() + 26.dp })))
    if (session.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = accent)
    if (result.isNotEmpty()) ResultPanel(session, actions)

    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (encrypt) "Text to protect" else "Encrypted message", Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, color = WhiteText)
            GlassButton("Paste", Modifier.widthIn(max = 146.dp), Icons.Outlined.ContentPaste,
                enabled = ready, onClick = actions.paste)
        }
        if (!encrypt) Imports(actions, ready, false)
        val text = session.input
        if (text.length > 16_384) {
            Text(text.take(1000), maxLines = 5, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace)
            Hint("Preview of a large input. The full text will be processed.")
            GlassButton("Clear input", enabled = ready) { session.load("") }
        } else {
            OutlinedTextField(
                text, { session.load(it) },
                Modifier.fillMaxWidth().testTag(if (encrypt) "shield_raw_input" else "unshield_payload_input"),
                minLines = 4, maxLines = 8, enabled = ready,
                placeholder = { Text(if (encrypt) "Message, note or VPN configuration" else "Paste a CS4P. or CS4R. message") },
                shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false,
                    keyboardType = if (encrypt) KeyboardType.Text else KeyboardType.Ascii)
            )
        }
        if (encrypt) Imports(actions, ready, true)
    }

    if (!recipient) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Password", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (encrypt) GlassButton("Generate Key", Modifier.widthIn(max = 146.dp), Icons.Outlined.Key,
                    tint = ScannerPurple, enabled = ready) { session.changePassword(generateHighEntropyKey(), true) }
            }
            PasswordField(session.password, session.visible, { session.visible = !session.visible },
                { session.changePassword(it) }, if (encrypt) "shield_password_input" else "unshield_password_input", ready)
            if (encrypt) {
                if (session.password.isEmpty()) Hint("Use a unique password of at least 16 characters, or generate a random key.")
                else Strength(session.password, session.generated.isNotEmpty())
            }
        }
    } else if (encrypt) {
        RecipientPanel(session)
    } else {
        IdentityPanel(session, actions)
    }
    session.error?.let { Text(it, color = Color(0xFFFFB9B5), style = MaterialTheme.typography.bodyMedium) }
    GlassButton(
        if (encrypt) "Encrypt text" else "Decrypt text",
        Modifier.fillMaxWidth().testTag(if (encrypt) "btn_shield" else "btn_unshield"),
        if (encrypt) Icons.Outlined.Lock else Icons.Outlined.LockOpen, tint = accent,
        primary = true, enabled = ready, onClick = session::submit
    )
    Hint(if (encrypt) "Opening another app or a file picker can clear your text. Import files before typing."
        else "Decrypted text clears after 30 seconds or when the app goes into the background.")
}

@Composable
private fun Imports(actions: EditorActions, enabled: Boolean, encrypt: Boolean) {
    @Composable fun FileAction() {
        GlassButton(if (encrypt) "Import text file" else "Import encrypted file",
            icon = Icons.Outlined.Description, tint = EmeraldGreen, enabled = enabled, onClick = actions.file)
    }
    if (!encrypt) FileAction()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassButton("Scan QR", Modifier.weight(1f), Icons.Outlined.QrCodeScanner, enabled = enabled, onClick = actions.scan)
        GlassButton("QR photo", Modifier.weight(1f), Icons.Outlined.PhotoLibrary, ScannerPurple,
            enabled = enabled, onClick = actions.photo)
    }
    if (encrypt) FileAction()
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color(0x55030B19), unfocusedContainerColor = Color(0x40030B19),
    focusedBorderColor = TechCyan, unfocusedBorderColor = Color(0x668FAFC5),
    focusedTextColor = WhiteText, unfocusedTextColor = WhiteText
)

@Composable
private fun PasswordField(
    value: String, visible: Boolean, toggle: () -> Unit, change: (String) -> Unit,
    tag: String, enabled: Boolean = true
) {
    OutlinedTextField(
        value, change, Modifier.fillMaxWidth().testTag(tag), singleLine = true, enabled = enabled,
        placeholder = { Text("Enter password") }, shape = RoundedCornerShape(18.dp), colors = fieldColors(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { RevealButton(visible, toggle) }
    )
}

@Composable
private fun RevealButton(visible: Boolean, toggle: () -> Unit) {
    IconButton(onClick = toggle) {
        Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
            if (visible) "Hide password" else "Show password", tint = TechCyan)
    }
}

@Composable
private fun Strength(value: String, generated: Boolean) {
    val tier = remember(value, generated) {
        if (generated) KeyStrengthEvaluator.StrengthTier.EXCELLENT
        else withPassword(value, KeyStrengthEvaluator::evaluate)
    }
    val color = when (tier) {
        KeyStrengthEvaluator.StrengthTier.WEAK -> Color(0xFFFFABAA)
        KeyStrengthEvaluator.StrengthTier.MEDIUM -> AmberAccent
        else -> EmeraldGreen
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(4) { i ->
            Spacer(Modifier.weight(1f).height(5.dp).background(if (i < tier.score) color else DarkBorder, RoundedCornerShape(4.dp)))
        }
        Text(if (generated) "256-bit random key" else tier.label, color = color, style = MaterialTheme.typography.labelLarge)
    }
    if (value.length < 16) Hint("At least 16 characters required.")
}

@Composable
internal fun Hint(text: String) {
    Text(text, color = SoftText, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun RecipientPanel(session: Session) {
    Panel {
        Text("Recipient’s public key", style = MaterialTheme.typography.titleMedium)
        Hint("Paste a CS4K. key here, or use the file and QR controls above before typing your message.")
        OutlinedTextField(session.recipient, session::changeRecipient, Modifier.fillMaxWidth().testTag("recipient_key"),
            enabled = !session.busy, maxLines = 3, colors = fieldColors(), shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii))
        val hash = remember(session.recipient) {
            if (session.recipient.isBlank()) null else runCatching { Engine.fingerprint(session.recipient) }.getOrNull()
        }
        if (hash != null) {
            Fingerprint(hash)
            Row(Modifier.fillMaxWidth().toggleable(session.verified, role = Role.Checkbox) { session.verified = it },
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(session.verified, null, Modifier.padding(12.dp))
                Text("I checked this fingerprint with the recipient through a trusted channel.")
            }
        } else if (session.recipient.isNotBlank()) Hint("Enter the complete CipherShield 4 public key.")
    }
}

@Composable
private fun Fingerprint(hash: String) {
    Text("SHA-256 fingerprint", style = MaterialTheme.typography.labelMedium, color = SoftText)
    Text(hash, color = TechCyan, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun IdentityPanel(session: Session, actions: EditorActions) {
    LaunchedEffect(session) {
        snapshotFlow { session.busy }.first { !it }
        if (session.ownKey.isEmpty() && session.keyAction == null) session.loadIdentity()
    }
    Panel {
        val key = session.ownKey
        Text("My recipient key", style = MaterialTheme.typography.titleMedium)
        if (key.isEmpty()) {
            Hint("Create a key on this device, then send the public key to anyone who wants to encrypt text for you.")
            GlassButton("Create my key", icon = Icons.Outlined.Key, enabled = !session.busy) { session.install() }
            GlassButton("Restore from backup file", enabled = !session.busy, onClick = actions.restore)
        } else {
            Fingerprint(remember(key) { Engine.fingerprint(key) })
            GlassButton("Copy public key", icon = Icons.Outlined.ContentCopy) { actions.copy("Public key", key, false) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("Show QR", Modifier.weight(1f), Icons.Outlined.QrCode) { session.qr = key }
                GlassButton("Save key", Modifier.weight(1f), Icons.Outlined.Save) { actions.save(key, "ciphershield-public.txt") }
            }
            Hint("Back up the private key before uninstalling or changing devices. Anyone with access to the unlocked app can decrypt messages.")
            GlassButton("Back up private key", tint = ScannerPurple, enabled = !session.busy) {
                session.keyAction = KeyAction.BACKUP
            }
        }
    }
}

@Composable
internal fun GlassDialog(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(dismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        Column(Modifier.fillMaxWidth().background(CosmicSurface, RoundedCornerShape(28.dp))
            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(28.dp))
            .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
            GlassButton("Cancel", onClick = dismiss)
        }
    }
}

@Composable
internal fun KeyDialog(session: Session, actions: EditorActions, action: KeyAction) {
    var pass by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val saving = action == KeyAction.BACKUP
    GlassDialog(if (saving) "Back up private key" else "Restore private key", session::dismissKeyDialog) {
        Hint(if (saving) "Choose a strong backup password with at least 16 characters. Keep it separate from the file. A lost password cannot be recovered."
            else "Enter your backup password. A restored key can open messages sent to its public key.")
        PasswordField(pass, show, { show = !show }, { if (it.length <= Engine.MAX_PASSWORD_CHARS) pass = it }, "backup_password")
        if (saving) {
            Strength(pass, false)
            Text("Confirm password")
            PasswordField(repeat, show, { show = !show }, { if (it.length <= Engine.MAX_PASSWORD_CHARS) repeat = it }, "backup_confirm")
        }
        session.error?.let { Text(it, color = Color(0xFFFFB9B5)) }
        GlassButton(if (saving) "Save encrypted backup" else "Restore key", primary = true,
            enabled = !session.busy && if (saving) pass == repeat && strong(pass) else pass.isNotEmpty()) {
            if (saving) session.exportKey(pass) { actions.save(it, "ciphershield-private-backup.txt") }
            else session.install(pass)
        }
    }
}

@Composable
private fun ResultPanel(session: Session, actions: EditorActions) {
    val encrypt = session.encrypting
    val result = session.output
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (encrypt) "Encrypted message" else "Decrypted text", Modifier.weight(1f),
                color = EmeraldGreen, style = MaterialTheme.typography.titleMedium)
            GlassButton("Clear", Modifier.widthIn(max = 146.dp), Icons.Outlined.DeleteOutline,
                tint = Color(0xFFFFA7A7), onClick = session::clear)
        }
        if (!encrypt) Countdown(session.expires)
        Text(remember(result) { result.take(8000) }, Modifier.fillMaxWidth()
            .background(Color(0x61040A16), RoundedCornerShape(16.dp)).padding(14.dp),
            maxLines = 12, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium)
        Hint("Copy and save use the full text, including any lines hidden in the preview.")
        if (encrypt && session.generated.isNotEmpty()) {
            var reveal by remember(result) { mutableStateOf(false) }
            Text("Generated password", color = ScannerPurple, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (reveal) session.generated else "•••• •••• ••••", Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                RevealButton(reveal) { reveal = !reveal }
                IconButton(onClick = { actions.copy("Generated password", session.generated, true) }) {
                    Icon(Icons.Outlined.ContentCopy, "Copy generated password", tint = TechCyan)
                }
            }
            Text("Keep the password before opening the file picker. Send it separately from the message.",
                color = AmberAccent, style = MaterialTheme.typography.bodyMedium)
        }
        GlassButton(if (encrypt) "Save encrypted file" else "Save decrypted text…", icon = Icons.Outlined.Save) {
            if (encrypt) actions.save(result, "ciphershield-message.txt") else session.confirmSave = true
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(if (encrypt) "Copy message" else "Copy decrypted text", Modifier.weight(1f), Icons.Outlined.ContentCopy) {
                if (encrypt || session.expires > SystemClock.elapsedRealtime())
                    actions.copy(if (encrypt) "Message" else "Decrypted text", result, !encrypt)
            }
            if (encrypt && result.length <= 2952) GlassButton("Show QR", Modifier.weight(1f), Icons.Outlined.QrCode,
                tint = ScannerPurple) { session.qr = result }
        }
        if (encrypt && result.length > 2952) Hint("Too large for one QR code. Save the encrypted file instead.")
    }
}

@Composable
private fun Countdown(deadline: Long) {
    val seconds by produceState(30, deadline) {
        while (true) {
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 0) break
            value = ((remaining + 999) / 1000).toInt()
            delay((remaining - 1) % 1000 + 1)
        }
    }
    Text("Clears in $seconds s", color = EmeraldGreen)
    LinearProgressIndicator(progress = { seconds / 30f }, Modifier.fillMaxWidth(), color = EmeraldGreen)
}

@Composable
internal fun AboutScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(76.dp))
            Column {
                Text("CipherShield", style = MaterialTheme.typography.headlineSmall)
                Text("Version " + BuildConfig.VERSION_NAME + " · Offline", color = TechCyan)
            }
        }
        Hint("Protect up to 5 MiB of UTF-8 text, including messages, notes and VPN configurations. Import a file, paste text or scan a QR code.")
        Text("Version 4 opens CS4P. and CS4R. messages only. Open older messages with the previous app before upgrading.", color = AmberAccent)
    }
    Panel {
        Text("Password", color = TechCyan, style = MaterialTheme.typography.titleMedium)
        Hint("Share a secret separately. Argon2id derives an AES-256-GCM key with a fresh salt, 32 MiB of memory and three passes. Generate Key creates a random 256-bit secret. The strength meter is an estimate.")
        HorizontalDivider(color = DarkBorder)
        Text("Recipient · Post-quantum", color = ScannerPurple, style = MaterialTheme.typography.titleMedium)
        Hint("Create a key under Decrypt → Recipient. Share your public key and verify its fingerprint separately. ML-KEM-1024 establishes a fresh AES-256-GCM key for each message. Anyone with the public key can send a message. The sender’s identity is unverified.")
        Hint("Your private key is encrypted with an Android Keystore key. Back it up before switching devices or uninstalling. There is no recovery service.")
    }
    Panel {
        Text("Privacy on this device", style = MaterialTheme.typography.titleMedium)
        Hint("CipherShield has no internet permission. External apps and cloud file providers can use their own connections. Use a trusted keyboard and a local folder.")
        Hint("Decrypted text clears after 30 seconds. Leaving the app clears the editor. A file export retains the selected text until writing finishes. Saved plaintext never expires.")
        Hint("Sensitive copies use Android’s sensitive flag. The app tries to clear them after 60 seconds. Android may block this. Screen protection and memory clearing are best effort.")
        HorizontalDivider(color = DarkBorder)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("Developed by SONIX", color = TechCyan, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = {
                try {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                        "https://github.com/Sownix21".toUri()))
                } catch (_: RuntimeException) {
                    android.widget.Toast.makeText(context, R.string.github_profile_unavailable, android.widget.Toast.LENGTH_SHORT).show()
                }
            }) {
                Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_github),
                    androidx.compose.ui.res.stringResource(R.string.open_sonix_github), tint = SoftText)
            }
        }
    }
}
