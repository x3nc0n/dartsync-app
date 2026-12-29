package io.github.x3nc0n.dartsync.data

import android.util.AtomicFile
import java.io.File
import java.io.IOException

/** One small file per key, replaced atomically so a power cut cannot leave half a file. */
class FileKeyValue(private val directory: File) : KeyValue {
    init {
        directory.mkdirs()
    }

    private fun file(key: String) = AtomicFile(File(directory, "$key.json"))

    override fun get(key: String): String? = try {
        file(key).readFully().decodeToString()
    } catch (_: IOException) {
        null
    }

    override fun set(key: String, value: String): Boolean {
        val target = file(key)
        val stream = try {
            target.startWrite()
        } catch (_: IOException) {
            return false
        }
        return try {
            stream.write(value.encodeToByteArray())
            target.finishWrite(stream)
            true
        } catch (_: IOException) {
            target.failWrite(stream)
            false
        }
    }

    override fun remove(key: String) = file(key).delete()
}
