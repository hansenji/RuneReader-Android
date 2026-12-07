package dev.vikingsen.runereader.core.archive

internal expect inline fun <R> platformSynchronized(lock: Any, block: () -> R): R
