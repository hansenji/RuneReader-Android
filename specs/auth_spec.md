# Specification: Kavita Authentication, Token Refresh & Local-Only Mode

This specification defines how **Rune Reader** authenticates against a self-hosted **Kavita** server, stores credentials securely, refreshes JWTs, authenticates image/page requests, and supports an optional Local-Only mode.

---

## 1. Overview & Modes

Rune Reader supports two operating modes:
1. **Connected Mode (Kavita Server)**: Single active Kavita server connection using username/password login. Acquires a JWT **Access Token**, a **Refresh Token**, and the user's **API Key** (used by Kavita's image and reader endpoints).
2. **Local-Only Mode**: Users may skip login on the welcome screen ("Use Local Only") to read local CBZ files from device storage without a Kavita server. A Kavita server can be connected later at any time from Settings.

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

Mirrors Skald's encrypted DataStore architecture:
- **Library**: `androidx.datastore:datastore-tink`
- **Encryption**: Tink AEAD (`AES256_GCM`) via `AeadSerializer` backed by `AndroidKeysetManager` (`android-keystore://runereader_datastore_master_key`).
- **Associated Data**: `"runereader_auth_tokens".encodeToByteArray()`
- **File**: `secure_tokens.pb`
- **Schema**:
  ```kotlin
  @Serializable
  data class SecureTokens(
      val accessToken: String? = null,
      val refreshToken: String? = null,
      val apiKey: String? = null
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
   - If `currentTimeSeconds >= threshold`, pause outgoing requests and refresh before dispatching.
2. **Layer 2 — Reactive `401 Unauthorized` Interceptor**:
   - If Kavita returns `401 Unauthorized` (clock drift, revocation, server restart), catch it in the Ktor plugin, acquire a mutex so only **one** refresh executes concurrently, refresh the token, and retry queued requests.

### C. Refresh Handshake
*   **Endpoint**: `POST /api/Account/refresh-token`
*   **Request Body**:
    ```json
    {
      "token": "<current_access_token>",
      "refreshToken": "<stored_refresh_token>"
    }
    ```
*   **Response (`200 OK`)**: Returns new `{ "token": "...", "refreshToken": "..." }`, which are saved atomically to `SecureTokens`.

### D. Session Expiry & Same-User Cache Retention Policy
If refresh fails with `401` or the refresh token is invalid:
1. Clear `accessToken` and `refreshToken` from `SecureTokens` (do **not** immediately wipe Room caches or downloaded comics).
2. Prompt the user to re-authenticate (while still allowing offline reading of downloaded comics and local CBZ files).
3. Upon re-login, compare the authenticated `serverUrl` + `username` with the previous session:
   - **Same Server & Same User**: Keep all Room caches, downloaded chapters, and queued offline progress intact; flush pending progress sync.
   - **Different Server or Different User**: Wipe Kavita-scoped Room tables and Kavita offline downloads (preserving standalone user-imported local CBZ entries), reset sync state, and sync the new account's libraries.

---

## 6. Authenticated Image & Reader Page Loading (Coil 3)

Kavita's image and page streaming endpoints (`/api/Image/series-cover`, `/api/Image/volume-cover`, `/api/Image/chapter-cover`, `/api/Reader/image`) require authentication (`apiKey` query param and/or `Authorization: Bearer` header depending on Kavita version).

To avoid leaking credentials into Room caches, logs, or UI models:
- **Never store `apiKey` or `token` inside persisted cover URLs or UI models.**
- Domain/UI models reference logical image keys (e.g., `KavitaImage.SeriesCover(seriesId)`, `KavitaImage.ReaderPage(chapterId, page)`).
- A custom Coil 3 `Fetcher.Factory` backed by the authenticated Ktor `HttpClient` resolves the server base URL, attaches `Authorization: Bearer <token>` and the `apiKey` from `SecureTokens` at request time, and strips sensitive query parameters from HTTP logs.
- Coil disk cache keys are derived from the logical `(serverUrl, entityType, id, page)` tuple—never the raw secret `apiKey`.
