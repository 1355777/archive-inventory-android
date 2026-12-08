package dz.archive.inventory

import android.content.Context
import org.json.JSONObject
import java.io.File

class ArchiveStore(context: Context) {
    private val file = File(context.filesDir, "archive-shared-store.json")
    private var revision = 0L
    private var values = JSONObject()

    init { synchronized(this) { readDisk() } }

    private fun readDisk() {
        try {
            if (file.exists()) {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                revision = root.optLong("revision", 0L)
                values = root.optJSONObject("data") ?: JSONObject()
            }
        } catch (_: Exception) { revision = 0L; values = JSONObject() }
    }

    private fun writeDisk() {
        val root = JSONObject().put("revision", revision).put("data", values)
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(root.toString(), Charsets.UTF_8)
        if (!temp.renameTo(file)) { file.writeText(root.toString(), Charsets.UTF_8); temp.delete() }
    }

    @Synchronized fun snapshot(): JSONObject = JSONObject().put("revision", revision).put("data", JSONObject(values.toString()))

    @Synchronized fun update(key: String, value: String?, removed: Boolean): JSONObject {
        if (removed) values.remove(key) else values.put(key, value ?: "")
        revision++
        writeDisk()
        return JSONObject().put("revision", revision)
    }
}
