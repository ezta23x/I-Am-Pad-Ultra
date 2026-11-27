package io.github.ezta23x.impadultra.core

import android.app.Application
import android.os.Build
import java.io.File

/**
 * Resolves the current Android process name across API 27+, LSPosed, and Zygisk modes.
 */
internal object ProcessResolver {

    fun resolve(moduleProcessName: String?): String? {
        moduleProcessName?.takeIf { it.isNotBlank() }?.let { return it }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { Application.getProcessName() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }

        val cmdlineBytes = runCatching { File("/proc/self/cmdline").readBytes() }.getOrNull()
        return parseCmdline(cmdlineBytes)
    }

    internal fun parseCmdline(bytes: ByteArray?): String? {
        if (bytes == null || bytes.isEmpty()) return null
        val nullIndex = bytes.indexOf(0.toByte())
        val end = if (nullIndex >= 0) nullIndex else bytes.size
        if (end == 0) return null
        return String(bytes, 0, end, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
    }
}
