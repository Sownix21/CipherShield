<img src="docs/assets/ciphershield-icon.svg" width="112" height="112" alt="CipherShield icon: a text document sealed with a lock">

# CipherShield

[فارسی](README.fa.md)

CipherShield 4.0 protects text on Android 8 and newer. Encrypt a message, a note or a VPN configuration on your device, then send the encrypted copy through an app you choose. CipherShield works offline without an account.

**Before upgrading** • Version 4 cannot open CSv1, CSv2 or CSv3 messages. If you still need an older message, open it in a compatible version first. Re-encrypt the text in version 4 and verify that you can open it before discarding the old copy.

## What can I protect?

Type or paste text, scan a QR code, choose a QR photo or import a UTF-8 file up to **5 MiB**. Filename extensions do not matter. Persian, emoji, spaces and line endings are preserved. Supported examples include SMS text you paste yourself, WireGuard and OpenVPN configurations, JSON and CSV. CipherShield has no access to your SMS inbox. It does not configure a VPN or encrypt binary documents.

## Choose a mode

### Password · share one secret

1. Open **Encrypt → Password**. Import any file before typing. Opening a picker can clear the editor.
2. Enter a unique password of at least 16 characters rated Strong or Excellent, or tap **Generate Key** for a random 256-bit secret.
3. Tap **Encrypt text**. If you generated a password, use the eye or copy button and keep it somewhere safe **before leaving the screen**.
4. Copy the encrypted message, show its QR code or choose **Save encrypted file**. Give the password to the recipient through a separate trusted channel.
5. The recipient opens **Decrypt → Password**, loads the message, enters the exact password and taps **Decrypt text**.

Argon2id derives a key from the password and a fresh random salt. AES-256-GCM encrypts the text and detects changes. A weak password can still be guessed offline. There is no password reset.

### Recipient · post-quantum key exchange

1. The recipient opens **Decrypt → Recipient → Create my key**. Use **Back up private key** and keep the encrypted backup and its password separately.
2. The recipient shares only the **public key** by file, QR or copy. The sender loads it in **Encrypt → Recipient** and compares the entire fingerprint with the recipient in person or through another trusted channel.
3. After checking the fingerprint, the sender confirms it, enters the message and taps **Encrypt text**. Send the encrypted result. Large messages work best as files.
4. The recipient opens **Decrypt → Recipient** on the device holding the matching key, loads the message and taps **Decrypt text**.

ML-KEM-1024 establishes a fresh shared key for AES-256-GCM. The public key lets anyone send you a message. Confirm the sender separately if their identity matters. Password mode uses symmetric cryptography. Only recipient mode uses ML-KEM.

**Changing devices** • On a fresh installation, choose **Decrypt → Recipient → Restore from backup file** before creating another key. Select your encrypted backup and enter its password. Check the restored fingerprint. Each installation holds one key and refuses to overwrite it. Losing the device key and its backup makes existing recipient messages unrecoverable.

## Privacy and handling

- Decrypted text clears after **30 seconds**. Large inputs and results use shortened previews. Copy and save use the full text. A saved plaintext file never expires.
- Changing tabs or backgrounding the app clears the editor. An explicit export retains the chosen output while you select a destination and the app writes it. The device key persists across sessions.
- Sensitive copies are marked for Android and the app tries to clear that clipboard entry after **60 seconds**. Android restrictions, process termination and other clipboard apps can prevent complete removal.
- CipherShield has no internet permission. An external file provider, keyboard or messaging app can use its own connection. Choose a trusted local folder for sensitive files. The original file stays where it was.

See the [security model and message formats](SECURITY.md) for limits and compatibility.

Developed by **SONIX** · [GPL-3.0-only](LICENSE) · [Third-party notices](NOTICE.md)
