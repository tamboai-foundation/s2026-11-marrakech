package ai.tambo.foundation.ngoma.services

import ai.tambo.foundation.ngoma.models.Media
import ai.tambo.foundation.ngoma.models.MediaType
import ai.tambo.foundation.ngoma.models.MessageAttachment
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.field.media.utils.TFile
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

object MediaService {
    const val MAX_MEDIA_BYTES = 256 * 1024

    private var nextFileSuffix = 0

    suspend fun read(mediaId: Long, userId: Long): String =
        TGate.dataResult(default = "") {
            val media = Media.tms.get(mediaId) ?: return@dataResult ""
            if (User.tms.get(userId) == null) return@dataResult ""
            val postReference = Post.tms.all().any {
                it.media.exists() && it.media_._id_ == mediaId && !it.deletedAt.exists()
            }
            val messageReference = MessageAttachment.tms.all().firstOrNull { it.media_._id_ == mediaId }
                ?.message_?.takeIf {
                    !it.deletedAt.exists() && !ConversationMemberLookup.isNotMember(it.conversation_._id_, userId)
                } != null
            if (!postReference && !messageReference) return@dataResult ""

            val bytes = readBytes(media) ?: return@dataResult ""
            Json.encodeToString(JsonObject.serializer(), mediaJson(media, bytes))
        }

    context(TmsScope)
    internal fun create(ownerId: Long, filename: String, mimeType: String, bytes: ByteArray): Media? {
        if (bytes.size > MAX_MEDIA_BYTES) return null
        val cleanFilename = cleanFilename(filename) ?: return null
        val cleanMimeType = mimeType.trim().lowercase().take(127).ifEmpty { "application/octet-stream" }
        val owner = User.tms.get(ownerId) ?: return null
        val path = nextPath(ownerId, cleanFilename)
        val file = TFile(path)
        file.writeBytes(bytes)
        val key = storageKey(path)
        val persisted = readLocalStorage(key)
        if (persisted == null || persisted.length != bytes.size * 2) {
            file.delete()
            removeLocalStorage(key)
            return null
        }

        val media = Media()
        try {
            media.owner_ = owner
            media.file_ = file
            media.kind_ = when {
                cleanMimeType.startsWith("image/") -> MediaType.IMAGE
                cleanMimeType.startsWith("video/") -> MediaType.VIDEO
                else -> MediaType.DOCUMENT
            }
            media.filename_ = cleanFilename
            media.mimeType_ = cleanMimeType
            media.size_ = bytes.size.toLong()
            media.path_ = path
            media.createdAt_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
            Media.tms.save(media)
            return media
        } catch (error: Throwable) {
            file.delete()
            removeLocalStorage(key)
            throw error
        }
    }

    context(TmsScope)
    internal fun deleteIfUnreferenced(mediaId: Long) {
        if (MessageAttachment.tms.all().any { it.media_._id_ == mediaId }) return
        if (Post.tms.all().any { it.media.exists() && it.media_._id_ == mediaId }) return
        val media = Media.tms.all().firstOrNull { it._id_ == mediaId } ?: return
        val path = media.path_.ifBlank { media.file_.path() }
        TFile(path).delete()
        removeLocalStorage(storageKey(path))
        Media.tms.delete(media)
    }

    internal fun decodeBytes(bytesJson: String): ByteArray? = try {
        val bytes = Json.decodeFromString<List<Int>>(bytesJson)
        if (bytes.size > MAX_MEDIA_BYTES || bytes.any { it !in 0..255 }) null
        else bytes.map(Int::toByte).toByteArray()
    } catch (_: Throwable) {
        null
    }

    internal fun cleanFilename(filename: String): String? {
        val clean = filename.trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .filter { it >= ' ' && it != '\u007f' }
            .take(255)
        return clean.takeIf { it.isNotBlank() }
    }

    private fun nextPath(ownerId: Long, filename: String): String {
        val extension = filename.substringAfterLast('.', "")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .take(12)
            .takeIf { it.isNotEmpty() }
            ?.let { ".$it" }
            .orEmpty()
        while (true) {
            val path = "ngoma-media/$ownerId/${Clock.System.now().toEpochMilliseconds()}_${nextFileSuffix++}$extension"
            if (!TFile(path).exists() && readLocalStorage(storageKey(path)) == null) return path
        }
    }

    private fun readBytes(media: Media): ByteArray? {
        val path = media.path_.ifBlank { media.file_.path() }
        val hex = readLocalStorage(storageKey(path)) ?: return null
        if (hex.length % 2 != 0 || hex.length.toLong() / 2 != media.size_) return null
        val bytes = ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toIntOrNull(16)?.toByte() ?: return null
        }
        media.file_.writeBytes(bytes)
        return bytes
    }

    private fun mediaJson(media: Media, bytes: ByteArray): JsonObject = buildJsonObject {
        put("id", JsonPrimitive(media._id_))
        put("filename", JsonPrimitive(media.filename_))
        put("mimeType", JsonPrimitive(media.mimeType_))
        put("size", JsonPrimitive(media.size_))
        put("kind", JsonPrimitive(media.kind_.name))
        put("bytes", JsonArray(bytes.map { JsonPrimitive(it.toInt() and 0xff) }))
    }

    private fun storageKey(path: String) = "tmodeler__file__$path"

    private fun readLocalStorage(key: String): String? = try {
        mediaJsGet(key)
    } catch (_: Throwable) {
        null
    }

    private fun removeLocalStorage(key: String) {
        try {
            mediaJsRemove(key)
        } catch (_: Throwable) {
        }
    }

}

private object ConversationMemberLookup {
    context(TmsScope)
    fun isNotMember(conversationId: Long, userId: Long): Boolean =
        ai.tambo.foundation.ngoma.models.ConversationMember.tms.all().none {
            it.conversation_._id_ == conversationId && it.user_._id_ == userId
        }
}

private fun mediaJsGet(key: String): String? = js("localStorage.getItem(key)")

private fun mediaJsRemove(key: String): Unit = js("localStorage.removeItem(key)")