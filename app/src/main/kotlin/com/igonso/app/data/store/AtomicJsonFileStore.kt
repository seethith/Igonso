package com.igonso.app.data.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

internal val IgonsoStoreJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
    isLenient = true
}

/**
 * Crash-safe atomic JSON file store with rolling `.bak` fallback & `fd.sync()`.
 * Pure JVM (zero Android imports) so persistence & corruption recovery are 100% unit-testable.
 */
class AtomicJsonFileStore<T>(
    private val targetFile: File,
    private val serializer: KSerializer<T>,
    private val json: Json = IgonsoStoreJson,
) {
    private val lock = Any()
    private val tmpFile: File get() = File(targetFile.parentFile, "${targetFile.name}.tmp")
    private val bakFile: File get() = File(targetFile.parentFile, "${targetFile.name}.bak")

    fun exists(): Boolean = targetFile.exists() && targetFile.length() > 2L

    fun readOrNull(): T? = synchronized(lock) {
        decodeFile(targetFile) ?: decodeFile(bakFile)
    }

    fun readOrDefault(defaultValue: T): T = readOrNull() ?: defaultValue

    fun write(value: T): Boolean = synchronized(lock) {
        runCatching {
            targetFile.parentFile?.mkdirs()
            val encoded = json.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)
            val tmp = tmpFile
            FileOutputStream(tmp).use { fos ->
                fos.write(encoded)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (targetFile.exists() && targetFile.length() > 2L) {
                runCatching { targetFile.copyTo(bakFile, overwrite = true) }
            }
            if (!tmp.renameTo(targetFile)) {
                tmp.copyTo(targetFile, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun delete() = synchronized(lock) {
        runCatching { targetFile.delete() }
        runCatching { bakFile.delete() }
        runCatching { tmpFile.delete() }
    }

    private fun decodeFile(file: File): T? {
        if (!file.exists() || file.length() <= 2L) return null
        return runCatching {
            val text = file.readText(Charsets.UTF_8)
            if (text.isBlank()) return@runCatching null
            json.decodeFromString(serializer, text)
        }.getOrNull()
    }
}
