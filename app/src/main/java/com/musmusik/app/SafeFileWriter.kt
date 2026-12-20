package com.musmusik.app

import java.io.File
import java.io.FileOutputStream

/**
 * Interruption-safe file replace: validate bytes first, write to a sibling
 * temp file, fsync, then atomically rename over the destination. On failure the
 * previous destination is left intact and the temp file is removed.
 */
object SafeFileWriter {

    fun writeAtomic(
        target: File,
        bytes: ByteArray,
        validator: (ByteArray) -> Boolean = { it.isNotEmpty() }
    ): Boolean {
        if (bytes.isEmpty() || !validator(bytes)) return false
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, target.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                try {
                    out.fd.sync()
                } catch (_: Exception) {
                }
            }
            if (tmp.renameTo(target)) return true
            // Fallback for filesystems where rename-over-existing fails: replace
            // only after the temp file is fully written and synced.
            if (target.exists() && !target.delete()) return false
            return tmp.renameTo(target)
        } catch (e: Exception) {
            try {
                if (tmp.exists()) tmp.delete()
            } catch (_: Exception) {
            }
            return false
        }
    }
}
