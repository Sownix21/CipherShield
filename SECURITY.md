# CipherShield 4.0 security model

CipherShield handles UTF-8 text locally on Android 8 and later. The app requests camera access for live QR scanning and uses Android’s document picker. The manifest excludes internet access, disables backups and requests overlay protection on supported Android versions. The app requests secure windows. These measures depend on the operating system.

## Version 4 message formats

The five-character ASCII prefix identifies a domain. A canonical, padded, standard Base64 body follows. Spaces, tabs and line wrapping are accepted in the body within the input bound. New messages have no line breaks. Version 4 has no legacy decryption path.

| Prefix | Body before Base64 encoding | Intended use |
| --- | --- | --- |
| CS4P. | 16-byte salt, 12-byte nonce, ciphertext, 16-byte tag | Password message |
| CS4R. | 1,568-byte ML-KEM encapsulation, 12-byte nonce, ciphertext, 16-byte tag | Recipient message |
| CS4K. | 1,568-byte ML-KEM-1024 public key | Public key exchange |
| CS4B. | 16-byte salt, 12-byte nonce, encrypted 64-byte private seed, 16-byte tag | Password-protected private backup |

Each encrypted domain uses AES-256-GCM. Additional authenticated data is the exact prefix followed by the raw salt or encapsulation and nonce, in that order. Authentication must succeed before UTF-8 decoding or restoring key material. Plaintext is limited to 5 MiB. The public key fingerprint is SHA-256 over its decoded bytes. Compare the entire fingerprint through an authenticated channel to prevent key substitution.

- Password messages and backups use Argon2id v1.3, 32,768 KiB, three passes, one lane, a fresh random salt and a 32-byte output. These parameters are fixed for this format. Passwords are UTF-8 without normalization. The generator encodes 32 random bytes as unpadded URL-safe Base64. The strength indicator is only a heuristic. Human-chosen secrets can be guessed offline.
- Recipient messages use the shared secret of a fresh ML-KEM-1024 encapsulation as the AES key. CipherShield uses Bouncy Castle’s lightweight implementation. The post-quantum claim applies to this key establishment step. Anyone with the public key can compose a message. The format does not provide signatures, forward secrecy or replay prevention. A compromised private key can expose previously recorded messages.
- Each installation has one recipient identity. Its random 64-byte seed is encrypted with a separate Android Keystore AES-256-GCM key. The encrypted file lives in the app’s no-backup directory. Hardware backing depends on the device. Private seed material is temporarily available in app memory. Anyone who can use the unlocked app can decrypt messages and create a backup. Keep the device locked and protect backup files and passwords separately.

## Exposure and lifecycle

Tab changes and backgrounding clear editor state and invalidate outstanding results. Public recipient information can remain in the current session. Plaintext results have a 30-second display deadline. Exporting intentionally retains the selected output while the picker is open and writing completes. Exported plaintext persists outside the app. A file provider or messaging app may sync your files. Local encryption leaves the original source intact.

Sensitive copies made with the app’s copy buttons use Android’s sensitive flag and a unique clipboard identifier. The app attempts to remove that entry after 60 seconds. Clipboard history, manual selection, background restrictions, process termination and third-party apps can defeat removal. Android and JVM strings, OS caches and library buffers prevent guaranteed memory erasure.

The app cannot protect data from a compromised OS, a malicious keyboard, accessibility software, shoulder surfing, or someone who obtains the required secrets. Message length, format and transfer metadata remain visible. There is no recovery service or remote revocation.

## Reporting

Send a private report to the maintainer using synthetic examples. Keep real keys, credentials, messages and backups out of public issues.
