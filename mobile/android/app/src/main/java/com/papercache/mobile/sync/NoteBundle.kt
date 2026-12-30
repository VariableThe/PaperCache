package com.papercache.mobile.sync

import com.papercache.mobile.util.NoteFiles
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal data class BundleHead(
    val noteId: String,
    val path: String,
    val revId: String,
    val hash: String,
    val bytes: Int,
)

internal class BundleTrace private constructor(
    val vaultId: String,
    val createdAt: String,
    val head: BundleHead,
    val revisions: List<String>,
    private val json: String,
) {
    fun checkpoint(): String = json

    fun asBundle(body: String): String {
        require(BundleCodec.hashOf(body) == head.hash && body.toByteArray().size == head.bytes)
        return JSONObject(json).put("bundle_version", 1).put("body", body).toString().also {
            require(it.toByteArray().size <= BundleCodec.BUNDLE_LIMIT)
        }
    }

    companion object {
        fun create(vault: JSONObject, records: JSONArray, head: BundleHead, revisions: List<String>): BundleTrace {
            val json = JSONObject().put("vault", vault).put("revisions", records).toString()
            return BundleTrace(vault.getString("vault_id"), vault.getString("created_at"), head, revisions, json)
        }
    }
}

internal data class NoteBundle(val trace: BundleTrace, val body: String)

internal object BundleCodec {
    const val TEXT_LIMIT = 256 * 1024
    const val BUNDLE_LIMIT = 2 * 1024 * 1024
    private const val REVISIONS_LIMIT = 64
    private val uuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    private val hexHash = Regex("^[0-9a-f]{64}$")
    private val timestamp = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z$")
    private val recordKeys = setOf(
        "format_version", "note_id", "parent_rev", "op", "path", "old_path", "content_hash",
        "content_length", "device_id", "created_at",
    )

    private fun clock() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
        isLenient = false
    }

    private fun validTime(value: String): Boolean = timestamp.matches(value) && runCatching {
        val format = clock()
        format.parse(value)?.let(format::format) == value
    }.getOrDefault(false)

    fun hashOf(body: String): String {
        require(Charsets.UTF_8.newEncoder().canEncode(body) && '\u0000' !in body)
        val bytes = body.toByteArray()
        require(bytes.size <= TEXT_LIMIT)
        return digest(bytes)
    }

    private fun digest(bytes: ByteArray): String {
        val hex = "0123456789abcdef"
        return buildString(64) {
            for (byte in MessageDigest.getInstance("SHA-256").digest(bytes)) {
                append(hex[(byte.toInt() ushr 4) and 15])
                append(hex[byte.toInt() and 15])
            }
        }
    }

    fun read(input: InputStream): NoteBundle {
        val bytes = ByteArray(BUNDLE_LIMIT + 1)
        var n = 0
        while (n < bytes.size) {
            val count = input.read(bytes, n, bytes.size - n)
            if (count < 0) break
            require(count > 0)
            n += count
        }
        require(n <= BUNDLE_LIMIT)
        val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, 0, n)).toString()
        return parse(text)
    }

    fun parse(text: String): NoteBundle {
        require(text.length <= BUNDLE_LIMIT && text.toByteArray().size <= BUNDLE_LIMIT)
        val obj = parseObject(text)
        require(obj.keys().asSequence().toSet() == setOf("bundle_version", "vault", "revisions", "body"))
        require(integer(obj, "bundle_version", 1) == 1)
        val trace = readTrace(obj.getJSONObject("vault"), obj.getJSONArray("revisions"))
        val body = obj.get("body") as? String ?: error("Expected UTF-8 text")
        require(trace.head.hash == hashOf(body) && trace.head.bytes == body.toByteArray().size)
        return NoteBundle(trace, body)
    }

    fun readCheckpoint(text: String): BundleTrace {
        require(text.length <= BUNDLE_LIMIT && text.toByteArray().size <= BUNDLE_LIMIT)
        val obj = parseObject(text)
        require(obj.keys().asSequence().toSet() == setOf("vault", "revisions"))
        return readTrace(obj.getJSONObject("vault"), obj.getJSONArray("revisions"))
    }

    private fun parseObject(text: String): JSONObject {
        // Android's JSONTokener is permissive. Bound nesting before parsing a user-selected file
        // and accept only the structural characters the interchange schema uses outside strings.
        var depth = 0
        var quoted = false
        var escape = false
        for (c in text) {
            if (quoted) {
                when {
                    escape -> {
                        require(c in "\"\\/bfnrtu")
                        escape = false
                    }
                    c == '\\' -> escape = true
                    c == '"' -> quoted = false
                    else -> require(c >= ' ')
                }
            } else {
                when (c) {
                    '"' -> quoted = true
                    '{', '[' -> require(++depth <= 6)
                    '}', ']' -> require(--depth >= 0)
                    else -> require(c in " \t\r\n,:-+0123456789.enulE")
                }
            }
        }
        require(!quoted && depth == 0)
        val tokens = JSONTokener(text)
        val value = tokens.nextValue() as? JSONObject ?: error("Expected an object")
        require(tokens.nextClean() == '\u0000')
        return value
    }

    private fun integer(obj: JSONObject, key: String, max: Int): Int {
        val number = obj.get(key) as? Number ?: error("Expected number")
        val value = number.toInt()
        require(value in 0..max && number.toDouble() == value.toDouble())
        return value
    }

    private fun string(obj: JSONObject, key: String): String =
        obj.get(key) as? String ?: error("Expected string")

    private fun revisionId(value: JSONObject, parent: String?): String {
        require(value.keys().asSequence().toSet() == recordKeys)
        require(integer(value, "format_version", 1) == 1)
        val noteId = string(value, "note_id")
        val path = string(value, "path")
        val contentHash = string(value, "content_hash")
        val textSize = integer(value, "content_length", TEXT_LIMIT)
        val device = string(value, "device_id")
        val time = string(value, "created_at")
        require(uuid.matches(noteId) && uuid.matches(device) && validTime(time))
        require(hexHash.matches(contentHash) && Charsets.UTF_8.newEncoder().canEncode(path))
        require(NoteFiles.toMarkdownPath(path) == path)
        require(value.get("parent_rev") == (parent ?: JSONObject.NULL))
        require(value.get("op") == "upsert" && value.get("old_path") == JSONObject.NULL)

        // All substituted strings are validated above and cannot contain a JSON escape character.
        // JSONObject encoders may escape '/', which is not part of the version 1 canonical bytes.
        val parentText = if (parent == null) "null" else "\"" + parent + "\""
        val canonical = """{"format_version":1,"note_id":"$noteId","parent_rev":$parentText,"op":"upsert","path":"$path","old_path":null,"content_hash":"$contentHash","content_length":$textSize,"device_id":"$device","created_at":"$time"}"""
        return digest(canonical.toByteArray())
    }

    private fun readTrace(vault: JSONObject, records: JSONArray): BundleTrace {
        require(vault.keys().asSequence().toSet() == setOf("format_version", "vault_id", "created_at"))
        require(integer(vault, "format_version", 1) == 1)
        require(uuid.matches(string(vault, "vault_id")) && validTime(string(vault, "created_at")))
        require(records.length() in 1..REVISIONS_LIMIT)
        val ids = ArrayList<String>(records.length())
        var previous: BundleHead? = null
        for (i in 0 until records.length()) {
            val entry = records.getJSONObject(i)
            require(entry.keys().asSequence().toSet() == setOf("rev_id", "record"))
            val r = entry.getJSONObject("record")
            val id = revisionId(r, previous?.revId)
            require(id == string(entry, "rev_id"))
            val current = BundleHead(
                string(r, "note_id"), string(r, "path"), id,
                string(r, "content_hash"), integer(r, "content_length", TEXT_LIMIT),
            )
            previous?.let { require(it.noteId == current.noteId && it.path == current.path) }
            ids.add(id)
            previous = current
        }
        return BundleTrace.create(vault, records, requireNotNull(previous), ids)
    }

    fun prepare(
        noteId: String,
        path: String,
        body: String,
        previous: BundleTrace?,
        deviceId: String,
        createdAt: String = clock().format(Date()),
        vaultId: String = UUID.randomUUID().toString(),
    ): BundleTrace {
        val bodyHash = hashOf(body)
        require(previous == null || previous.head.noteId == noteId && previous.head.path == path)
        if (previous?.head?.hash == bodyHash) return previous
        val metadata = previous?.let { JSONObject(it.checkpoint()) }
        val vault = metadata?.getJSONObject("vault") ?: JSONObject()
            .put("format_version", 1).put("vault_id", vaultId).put("created_at", createdAt)
        val records = metadata?.getJSONArray("revisions") ?: JSONArray()
        val record = JSONObject().put("format_version", 1).put("note_id", noteId)
            .put("parent_rev", previous?.head?.revId ?: JSONObject.NULL)
            .put("op", "upsert").put("path", path).put("old_path", JSONObject.NULL)
            .put("content_hash", bodyHash).put("content_length", body.toByteArray().size)
            .put("device_id", deviceId).put("created_at", createdAt)
        records.put(JSONObject().put("rev_id", revisionId(record, previous?.head?.revId)).put("record", record))
        return readTrace(vault, records)
    }
}
