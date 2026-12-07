package dev.vikingsen.runereader.core.network

class KavitaHttpException(
    val statusCode: Int,
    message: String,
) : Exception(message)

class MissingServerUrlException : IllegalStateException("Kavita server URL is not configured")

class UnauthenticatedException : IllegalStateException("Kavita access token is missing")
