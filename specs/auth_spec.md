# Specification: Authentication, Credential Storage & Local-Only Mode

This specification defines how **Rune Reader** authenticates against self-hosted **Kavita** servers, **OPDS** catalogs, and **KOSync** servers, stores credentials securely, refreshes JWTs, authenticates image/page requests, and supports an optional Local-Only mode.

---

## 1. Overview & Modes

Rune Reader supports two operating modes for Kavita (OPDS catalogs and KOSync are configured independently in Settings and work in either mode; see §7):
1. **Connected Mode (Kavita Servers)**: One or more saved Kavita server profiles (`ServerProfile`), each using username/password login. Each profile acquires its own JWT **Access Token**, **Refresh Token**, and **API Key** (used by Kavita's image and reader endpoints). Profiles are deduplicated by `(normalizedServerUrl, username)` so multiple accounts on the same server URL are supported as separate profiles, while re-authenticating the same URL + username updates that existing profile in place.
2. **Local-Only Mode**: Users may skip login on the welcome screen ("Use Local Only") to read local CBZ/PDF/EPUB files from device storage without a Kavita server. One or more Kavita servers can be connected later at any time from Settings or the Library server switcher.

---

## 2. Host Normalization & Server Validation

Users may enter arbitrary self-hosted URLs (local IPs, custom ports, reverse proxies, subpath deployments):
- Trim whitespace and trailing slashes.
- If no scheme is provided, default to `https://` (allowing `http://` when explicitly specified for local LAN IPs).
- Validate connectivity before or during login against Kavita's public server info / login endpoint.

---

## 3. Kavita Login Flow

*   **Endpoint**: `POST /api/Account/login`
*   **Headers**: `Content-Type: application/json`

### Request Body
```json
{
  "username": "user_username",
  "password": "user_password",
  "apiKey": ""
}
```

### Response Body (`200 OK` — `UserDto`)
```json
{
  "username": "user_username",
  "email": "user@example.com",
  "token": "<access_token_jwt>",
  "refreshToken": "<refresh_token_string>",
  "apiKey": "<kavita_api_key>",
  "kavitaVersion": "0.8.x"
}
```

- All three secrets (`token`, `refreshToken`, `apiKey`) are persisted immediately in the Tink-encrypted DataStore.
- The non-sensitive server URL and username are stored in app preferences so the app can validate same-user re-authentication.

---

## 4. Persistent Token Storage (Tink-Encrypted DataStore)

Mirrors Skald's encrypted DataStore architecture, behind the KMP `TokenStorage` interface in `:core:preferences`:
- **Library**: `androidx.datastore:datastore-tink`
- **Encryption**: Tink AEAD (`AES256_GCM`) via `AeadSerializer`.
- **Associated Data**: `"runereader_auth_tokens".encodeToByteArray()`
- **File**: `secure_tokens.pb`
- **Android (`TinkTokenStorage`)**: Keyset managed by `AndroidKeysetManager` and wrapped by the Android Keystore master key (`android-keystore://runereader_datastore_master_key`). Tokens are excluded from Auto Backup; if the keyset or token file is corrupt or unreadable (e.g., restored to a new device), the store is reset to empty and the user re-authenticates.
- **Desktop JVM (`JvmTinkTokenStorage`)**: Keyset stored as `runereader_tink_keyset.json` alongside `secure_tokens.pb` in the per-OS config directory (`~/Library/Application Support/RuneReader`, `%APPDATA%\RuneReader`, or `$XDG_CONFIG_HOME/runereader`), with POSIX `0600` permissions where supported.
- **Schema (`SecureTokenStore`)**:
  ```kotlin
  @Serializable
  data class SecureTokens(
      val accessToken: String? = null,
      val refreshToken: String? = null,
      val apiKey: String? = null,
  )

  @Serializable
  data class SecureTokenStore(
      val tokensByServer: Map<String, SecureTokens> = emptyMap(),
      val opdsPasswordsByCatalog: Map<String, String> = emptyMap(),
      val kosyncPassword: String? = null,
      // Legacy top-level fields retained for seamless single-server upgrade to serverId = "default"
      val accessToken: String? = null,
      val refreshToken: String? = null,
      val apiKey: String? = null,
  )
  ```

---

## 5. Request Authorization & Dual-Layer Token Refresh

### A. JSON API Authorization
Every outgoing Kavita `/api/...` request (excluding `/api/Account/login` and `/api/Account/refresh-token`) attaches:
```http
Authorization: Bearer <access_token>
```

### B. Dual-Layer Refresh Strategy
1. **Layer 1 — Proactive Preemptive Refresh**:
   - Parse the JWT `exp` and `iat` claims locally without network calls.
   - Calculate `threshold = exp - ((exp - iat) * 0.05)`.
   - If `currentTimeSeconds >= threshold`, pause outgoing requests for that `serverId` and refresh before dispatching.
2. **Layer 2 — Reactive `401 Unauthorized` Interceptor**:
   - If Kavita returns `401 Unauthorized` (clock drift, revocation, server restart), catch it in the Ktor plugin, acquire a per-`serverId` mutex so only **one** refresh executes concurrently per server, refresh the token, and retry queued requests.

### C. Refresh Handshake
*   **Endpoint**: `POST /api/Account/refresh-token`
*   **Request Body**:
    ```json
    {
      "token": "<current_access_token>",
      "refreshToken": "<stored_refresh_token>"
    }
    ```
*   **Response (`200 OK`)**: Returns new `{ "token": "...", "refreshToken": "..." }`, which are saved atomically to `SecureTokenStore` under that `serverId`.

### D. Session Expiry, Profile Deduplication & Scoped Removal
If refresh fails with `401` or the refresh token is invalid for a given `serverId`:
1. Clear `accessToken` and `refreshToken` for that `serverId` only (do **not** immediately wipe Room caches or downloaded comics, and do not disturb other connected servers).
2. Emit `AuthEvent.SessionExpired(serverId)`. If the expired server is the active server and the user is not actively reading, prompt to re-authenticate; secondary server expirations surface a badge in Settings without interrupting active reading.
3. Upon login, compare `(normalizedServerUrl, username)` against saved profiles:
   - **Existing Profile Match**: Update that profile's credentials in place, keep all Room caches, downloaded chapters, and queued offline progress intact, and flush pending progress sync for that `serverId`.
   - **New Server or Different User**: Create a new `ServerProfile` with a UUID `serverId`, store its isolated tokens, and set it as active without wiping existing profiles.
4. **Removing a Profile**: Removing a single server profile cancels its pending downloads, clears only its `serverId`-scoped Room rows, Tink tokens, and `filesDir/offline_pages/<serverId>/` directory, and leaves all other server profiles and standalone local comics untouched.

---

## 6. Authenticated Image & Reader Page Loading (Coil 3)

Kavita's image and page streaming endpoints (`/api/Image/series-cover`, `/api/Image/volume-cover`, `/api/Image/chapter-cover`, `/api/Reader/image`) require authentication (`apiKey` query param and/or `Authorization: Bearer` header depending on Kavita version).

To avoid leaking credentials into Room caches, logs, or UI models:
- **Never store `apiKey` or `token` inside persisted cover URLs or UI models.**
- Domain/UI models reference logical image keys with `serverId` (e.g., `KavitaImage.SeriesCover(serverId, seriesId)`, `KavitaImage.ReaderPage(serverId, chapterId, page)`).
- A custom Coil 3 `Fetcher.Factory` backed by the authenticated Ktor `HttpClient` resolves the profile's server base URL, attaches `KavitaServerIdAttribute`, `Authorization: Bearer <token>`, and the profile's `apiKey` from `SecureTokenStore` at request time, and strips sensitive query parameters from HTTP logs.
- Coil disk/memory cache keys are derived from `"$serverId|${image.cacheId}"`—never the raw secret `apiKey`, and isolated per server profile.

---

## 7. OPDS Catalog & KOSync Credentials

Secrets for non-Kavita sources live in the same Tink-encrypted `SecureTokenStore`; only non-sensitive settings (URLs, usernames, server types) are stored in app preferences.

### A. OPDS Catalogs
- Each `OpdsCatalogProfile` (`id`, `name`, `catalogUrl`, optional `username`, `serverType`, `kosyncEnabled`, `kosyncUrlOverride`) is stored in preferences; its password is stored in `SecureTokenStore.opdsPasswordsByCatalog[catalogId]`.
- When `username` is set, `OpdsRemoteDataSource` and the Coil 3 `OpdsImageFetcher` attach `Authorization: Basic <base64(username:password)>` at request time. Coil cache keys (`OpdsImageKeyer`) are `"opds|<catalogId>|<url>"` and never contain credentials.
- Removing a catalog deletes its profile and stored password; books already downloaded from it remain in the Local Library.

### B. KOSync
- **Per-Catalog KOSync** (OPDS-sourced books): Reuses the catalog's credentials. `CALIBRE_WEB_AUTOMATED` catalogs authenticate to `<origin>/kosync` with HTTP Basic Auth; `KAVITA` catalogs use `<origin>/api/koreader/<AuthKey>` derived from the OPDS URL; `GENERIC` catalogs require an explicit `kosyncUrlOverride`.
- **Global KOSync** (side-loaded books): `KosyncConfig` (`serverType`, `serverUrl`, `username`, `deviceName`, `deviceId`, `matchMode`) is stored in preferences and the password in `SecureTokenStore.kosyncPassword`. `STANDARD` servers authenticate with `x-auth-user: <username>` and `x-auth-key: <md5(password)>`; `CALIBRE_WEB_AUTOMATED` uses HTTP Basic Auth; `KAVITA` embeds the auth key in the URL.
- Passwords and auth keys must never be logged (`SanitizedKtorLogger`) or included in UI models.
