package dev.vikingsen.runereader.core.network

import okio.IOException

/** Gives a failed download a message that can be shown to the user, instead of e.g. "unexpected end of stream". */
internal fun <T> Result<T>.withReadableConnectionError(): Result<T> {
    val error = exceptionOrNull() as? IOException ?: return this
    return Result.failure(IOException("Download failed. Check your connection and try again.", error))
}
