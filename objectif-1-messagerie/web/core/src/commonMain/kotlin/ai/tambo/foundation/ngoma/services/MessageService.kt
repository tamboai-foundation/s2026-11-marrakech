package ai.tambo.foundation.ngoma.services

import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.ConversationMember
import ai.tambo.foundation.ngoma.models.Message
import ai.tambo.foundation.ngoma.models.MessageAttachment
import ai.tambo.foundation.ngoma.models.MessageReaction
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

object MessageService {
    suspend fun messages(conversationId: Long, userId: Long): String =
        TGate.dataResult(default = "[]") {
            if (ConversationMember.tms.all().none {
                    it.conversation_._id_ == conversationId && it.user_._id_ == userId
                }
            ) return@dataResult "[]"

            val messages = Message.tms.all()
                .filter { it.conversation_._id_ == conversationId }
                .sortedBy { it.createdAt_.toInstant(TimeZone.UTC).toEpochMilliseconds() }

            Json.encodeToString(
                JsonArray.serializer(),
                buildJsonArray { messages.forEach { add(messageJson(it)) } },
            )
        }

    suspend fun send(conversationId: Long, authorId: Long, text: String, replyToId: Long = 0): Long {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return 0

        return TGate.dataResult(default = 0L) {
            val conversation = Conversation.tms.get(conversationId) ?: return@dataResult 0L
            val author = User.tms.get(authorId) ?: return@dataResult 0L
            if (ConversationMember.tms.all().none {
                    it.conversation_._id_ == conversationId && it.user_._id_ == authorId
                }
            ) return@dataResult 0L

            val reply = if (replyToId > 0) {
                Message.tms.all().firstOrNull { it._id_ == replyToId }?.takeIf {
                    it.conversation_._id_ == conversationId && !it.deletedAt.exists()
                } ?: return@dataResult 0L
            } else {
                null
            }

            val message = Message()
            message.conversation_ = conversation
            message.author_ = author
            message.text_ = cleanText
            message.createdAt_ = now()
            if (reply != null) message.replyTo_ = reply
            Message.tms.save(message)

            conversation.updatedAt_ = now()
            conversation.update()
            message._id_
        }
    }

    suspend fun sendWithAttachment(
        conversationId: Long,
        authorId: Long,
        text: String,
        replyToId: Long,
        filename: String,
        mimeType: String,
        bytesJson: String,
    ): Long {
        val cleanText = text.trim()
        val cleanFilename = MediaService.cleanFilename(filename) ?: return 0
        val bytes = MediaService.decodeBytes(bytesJson) ?: return 0

        return TGate.dataResult(default = 0L) {
            val conversation = Conversation.tms.get(conversationId) ?: return@dataResult 0L
            val author = User.tms.get(authorId) ?: return@dataResult 0L
            if (ConversationMember.tms.all().none {
                    it.conversation_._id_ == conversationId && it.user_._id_ == authorId
                }
            ) return@dataResult 0L

            val reply = if (replyToId > 0) {
                Message.tms.all().firstOrNull { it._id_ == replyToId }?.takeIf {
                    it.conversation_._id_ == conversationId && !it.deletedAt.exists()
                } ?: return@dataResult 0L
            } else {
                null
            }

            val media = MediaService.create(authorId, cleanFilename, mimeType, bytes) ?: return@dataResult 0L
            val message = Message()
            var messageSaved = false
            try {
                message.conversation_ = conversation
                message.author_ = author
                message.text_ = cleanText
                message.createdAt_ = now()
                if (reply != null) message.replyTo_ = reply
                Message.tms.save(message)
                messageSaved = true

                val attachment = MessageAttachment()
                attachment.message_ = message
                attachment.media_ = media
                attachment.position_ = 0
                MessageAttachment.tms.save(attachment)

                conversation.updatedAt_ = now()
                conversation.update()
                message._id_
            } catch (error: Throwable) {
                MessageAttachment.tms.all()
                    .filter { it.media_._id_ == media._id_ }
                    .forEach { MessageAttachment.tms.delete(it) }
                if (messageSaved) Message.tms.delete(message)
                MediaService.deleteIfUnreferenced(media._id_)
                throw error
            }
        }
    }

    suspend fun edit(messageId: Long, authorId: Long, text: String): Boolean {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return false

        return TGate.dataResult(default = false) {
            val message = Message.tms.all().firstOrNull { it._id_ == messageId } ?: return@dataResult false
            if (message.author_._id_ != authorId || message.deletedAt.exists()) return@dataResult false
            message.text_ = cleanText
            message.editedAt_ = now()
            message.update()
            true
        }
    }

    suspend fun delete(messageId: Long, authorId: Long): Boolean =
        TGate.dataResult(default = false) {
            val message = Message.tms.all().firstOrNull { it._id_ == messageId } ?: return@dataResult false
            if (message.author_._id_ != authorId || message.deletedAt.exists()) return@dataResult false
            val attachments = MessageAttachment.tms.all().filter { it.message_._id_ == messageId }
            val mediaIds = attachments.map { it.media_._id_ }.toSet()
            attachments.forEach { MessageAttachment.tms.delete(it) }
            mediaIds.forEach { MediaService.deleteIfUnreferenced(it) }
            message.deletedAt_ = now()
            message.update()
            true
        }

    suspend fun toggleReaction(messageId: Long, userId: Long, emoji: String): Boolean {
        val cleanEmoji = emoji.trim()
        if (cleanEmoji.isEmpty() || cleanEmoji.length > 16) return false

        return TGate.dataResult(default = false) {
            val message = Message.tms.all().firstOrNull { it._id_ == messageId } ?: return@dataResult false
            if (message.deletedAt.exists() || User.tms.get(userId) == null) return@dataResult false
            if (ConversationMember.tms.all().none {
                    it.conversation_._id_ == message.conversation_._id_ && it.user_._id_ == userId
                }
            ) return@dataResult false

            val existing = MessageReaction.tms.all().firstOrNull {
                it.message_._id_ == messageId && it.user_._id_ == userId && it.reaction_ == cleanEmoji
            }
            if (existing != null) {
                MessageReaction.tms.delete(existing)
            } else {
                val reaction = MessageReaction()
                reaction.message_ = message
                reaction.user_ = User.tms.get(userId) ?: return@dataResult false
                reaction.reaction_ = cleanEmoji
                reaction.createdAt_ = now()
                MessageReaction.tms.save(reaction)
            }
            true
        }
    }

    context(TmsScope)
    private fun messageJson(message: Message): JsonObject {
        val deleted = message.deletedAt.exists()
        val attachments = if (deleted) emptyList() else MessageAttachment.tms.all()
            .filter { it.message_._id_ == message._id_ }
            .sortedBy { it.position_ }
        val attachmentName = attachments.firstOrNull()?.media_?.filename_ ?: ""
        val reactionCounts = MessageReaction.tms.all()
            .filter { it.message_._id_ == message._id_ }
            .groupingBy { it.reaction_ }
            .eachCount()

        return buildJsonObject {
            put("id", JsonPrimitive(message._id_))
            put("conversationId", JsonPrimitive(message.conversation_._id_))
            put("authorId", JsonPrimitive(message.author_._id_))
            put("text", JsonPrimitive(if (deleted) "" else message.text_))
            put("time", JsonPrimitive(message.createdAt_.toInstant(TimeZone.UTC).toEpochMilliseconds()))
            if (message.replyTo.exists()) put("replyToId", JsonPrimitive(message.replyTo_._id_))
            put("edited", JsonPrimitive(message.editedAt.exists()))
            put("deleted", JsonPrimitive(deleted))
            if (attachmentName.isNotEmpty()) put("attachment", JsonPrimitive(attachmentName))
            put("attachments", buildJsonArray { attachments.forEach { add(attachmentJson(it)) } })
            put(
                "reactions",
                buildJsonObject {
                    reactionCounts.entries.sortedBy { it.key }.forEach { entry ->
                        put(entry.key, JsonPrimitive(entry.value))
                    }
                },
            )
        }
    }

    context(TmsScope)
    private fun attachmentJson(attachment: MessageAttachment): JsonObject {
        val media = attachment.media_
        return buildJsonObject {
            put("id", JsonPrimitive(attachment._id_))
            put("mediaId", JsonPrimitive(media._id_))
            put("filename", JsonPrimitive(media.filename_))
            put("mimeType", JsonPrimitive(media.mimeType_))
            put("size", JsonPrimitive(media.size_))
            put("kind", JsonPrimitive(media.kind_.name))
            put("position", JsonPrimitive(attachment.position_))
        }
    }

    private fun now() = Clock.System.now().toLocalDateTime(TimeZone.UTC)
}