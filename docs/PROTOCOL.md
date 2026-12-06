# CoDriver Companion protocol v2

Companion receives the authorization callback on an ephemeral IPv4 loopback port. CoDriver owns OAuth, account state, credential storage, model discovery and inference. Companion does not receive chat messages or OAuth tokens. The authorization code is present only in the transient loopback callback and authenticated handoff.

| Direction | Destination | Fields |
| --- | --- | --- |
| CoDriver to Companion | `codriver-companion://app/open` | Optional `vault`. Companion asks before adding a new vault name. |
| CoDriver to Companion | `codriver-companion://app/pair/v2` | `vault`, `request` UUID. |
| Companion to CoDriver | `obsidian://codriver-companion-pair-v2` | `vault`, matching `request`, unpadded base64url P-256 public `key` (DER SPKI). |
| CoDriver to Companion | `codriver-companion://signin/v2` | Exactly `vault`, `id`, `enc`, and `sealed`. |
| Companion to CoDriver | `obsidian://codriver-companion-return-v2` | `vault`, `id`, `phase=ready`, `port`, `mac`. |
| Browser to Companion | `http://127.0.0.1:<port>/auth/callback` | GET with OAuth callback query including `state`. |
| Browser to CoDriver | `obsidian://codriver-companion-return-v2` | `vault`, `id`, `phase=callback`, `mac`. |
| CoDriver to Companion | `http://127.0.0.1:<port>/handoff?proof=<mac>` | Authenticated GET. Returns `<payload>.<mac>` once and closes the listener. |
| CoDriver to Companion | `http://127.0.0.1:<port>/cancel?proof=<mac>` | Best-effort authenticated GET to discard the callback and close the listener. |

When started from CoDriver's pairing flow, Companion shows the vault name and installation key fingerprint in the pairing dialog. The user taps **Send public key** to return to CoDriver, compares the fingerprint there with the one shown in Companion, and confirms pairing. CoDriver then pins the P-256 public key. During the verification window, the user can also reopen Companion from the Android launcher and tap **View pairing fingerprint** to check the installation key independently.

The fingerprint is the first 12 bytes of SHA-256 of the DER SPKI, displayed in six groups of uppercase hexadecimal. The companion private key is generated for ECDH agreement in Android Keystore.

Each attempt uses [RFC 9180](https://www.rfc-editor.org/rfc/rfc9180.html) HPKE Base mode, DHKEM(P-256, HKDF-SHA256) (0x0010), HKDF-SHA256 (0x0001), and AES-128-GCM (0x0001), with one message at sequence zero. The `info` bytes are UTF-8 `codriver-companion/signin/v2`. The associated data is UTF-8 `codriver-v2\nlaunch\n<id>\n<vaultDigest>\n`, where `vaultDigest` is the unpadded base64url SHA-256 digest of UTF-8 `vault`. Each `\n` represents one LF byte. The sender generates a fresh ephemeral key. `enc` is the uncompressed 65-byte SEC1 point, and `sealed` is the ciphertext with the 16-byte GCM tag. Both fields use canonical unpadded base64url.

The plaintext is a sequence of five ASCII fields separated by LF with no final LF. The fields are the attempt ID, OAuth state, 32-byte HMAC key in unpadded base64url, vault digest, and ten-digit Unix issuance time in seconds. The attempt ID and OAuth state each encode 32 random bytes in unpadded base64url. Launch age must be at least -5 seconds and less than 120 seconds. Companion checks the outer ID and vault against the decrypted payload before opening the listener, and records accepted IDs through their launch expiry to reject replays across process restarts.

The HMAC-SHA256 input is UTF-8 `codriver-v2\n<phase>\n<id>\n<port>\n<payload>`. The MAC uses unpadded base64url. Payload is empty for `ready`, `callback`, `handoff`, and `cancel`. For `result` it is the unpadded base64url encoding of the original callback query as UTF-8.

The transport operates on the same device and profile. Vault routing uses display names, and renames or collisions can require pairing again. HPKE Base authenticates the recipient to CoDriver through the response MAC and does not authenticate the sender to Companion. A competing scheme handler can intercept the launch but cannot produce the expected response MAC without the pinned installation key. A process restart or timeout during sign-in requires a new attempt.

Protocol v2 replaces the unpublished RSA protocol. Update both components and pair again with the v2 fingerprint. CoDriver retains its existing OAuth account state. Keep future incompatible changes on a new versioned route.
