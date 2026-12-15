package ai.tambo.foundation.ngoma.services

import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.ConversationMember
import ai.tambo.foundation.ngoma.models.ConversationType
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

object ConversationService {
    suspend fun createGroup(title: String, creatorId: Long): Long {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return 0

        return TGate.dataResult(default = 0L) {
            val creator = User.tms.get(creatorId) ?: return@dataResult 0L
            val conversation = Conversation()
            conversation.kind_ = ConversationType.GROUPE
            conversation.title_ = cleanTitle
            conversation.createdBy_ = creator
            conversation.createdAt_ = now()
            Conversation.tms.save(conversation)
            addMemberRecord(conversation, creator)
            conversation._id_
        }
    }

    suspend fun createDirect(userId: Long, otherUserId: Long): Long {
        if (userId <= 0 || otherUserId <= 0 || userId == otherUserId) return 0

        return TGate.dataResult(default = 0L) {
            val creator = User.tms.get(userId) ?: return@dataResult 0L
            val other = User.tms.get(otherUserId) ?: return@dataResult 0L
            val members = ConversationMember.tms.all()
            val participants = setOf(userId, otherUserId)
            val existing = Conversation.tms.all().firstOrNull { conversation ->
                conversation.kind_ == ConversationType.DIRECT &&
                    members.filter { it.conversation_._id_ == conversation._id_ }
                        .map { it.user_._id_ }
                        .toSet() == participants
            }
            if (existing != null) return@dataResult existing._id_

            val conversation = Conversation()
            conversation.kind_ = ConversationType.DIRECT
            conversation.title_ = other.name_
            conversation.createdBy_ = creator
            conversation.createdAt_ = now()
            Conversation.tms.save(conversation)
            addMemberRecord(conversation, creator)
            addMemberRecord(conversation, other)
            conversation._id_
        }
    }

    suspend fun addMember(conversationId: Long, userId: Long, actorId: Long): Boolean =
        TGate.dataResult(default = false) {
            val conversation = Conversation.tms.all().firstOrNull { it._id_ == conversationId } ?: return@dataResult false
            if (conversation.kind_ != ConversationType.GROUPE) return@dataResult false
            if (User.tms.get(actorId) == null) return@dataResult false
            val user = User.tms.get(userId) ?: return@dataResult false
            if (memberFor(conversationId, actorId) == null || memberFor(conversationId, userId) != null) {
                return@dataResult false
            }
            addMemberRecord(conversation, user)
            true
        }

    suspend fun conversations(userId: Long): String =
        TGate.dataResult(default = "[]") {
            if (User.tms.get(userId) == null) return@dataResult "[]"
            val memberships = ConversationMember.tms.all().filter { it.user_._id_ == userId }
            val conversationsById = Conversation.tms.all().associateBy { it._id_ }
            val conversations = memberships
                .mapNotNull { membership ->
                    conversationsById[membership.conversation_._id_]?.let { conversation -> conversation to membership }
                }
                .sortedByDescending { it.first._id_ }

            Json.encodeToString(
                JsonArray.serializer(),
                buildJsonArray {
                    conversations.forEach { (conversation, membership) ->
                        add(conversationJson(conversation, membership))
                    }
                },
            )
        }

    suspend fun conversation(conversationId: Long, userId: Long): String =
        TGate.dataResult(default = "") {
            val conversation = Conversation.tms.all().firstOrNull { it._id_ == conversationId } ?: return@dataResult ""
            val membership = memberFor(conversationId, userId) ?: return@dataResult ""
            Json.encodeToString(JsonObject.serializer(), conversationJson(conversation, membership))
        }

    suspend fun updateTitle(conversationId: Long, userId: Long, title: String): Boolean {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return false

        return TGate.dataResult(default = false) {
            val conversation = Conversation.tms.all().firstOrNull { it._id_ == conversationId } ?: return@dataResult false
            if (conversation.createdBy_._id_ != userId) return@dataResult false
            conversation.title_ = cleanTitle
            conversation.updatedAt_ = now()
            conversation.update()
            true
        }
    }

    suspend fun markRead(conversationId: Long, userId: Long): Boolean =
        TGate.dataResult(default = false) {
            val membership = memberFor(conversationId, userId) ?: return@dataResult false
            membership.lastReadAt_ = now()
            membership.update()
            true
        }

    suspend fun setPreference(conversationId: Long, userId: Long, preference: String, value: Boolean): Boolean =
        TGate.dataResult(default = false) {
            val membership = memberFor(conversationId, userId) ?: return@dataResult false
            when (preference) {
                "pinned" -> {
                    membership.pinned_ = value
                    if (value) membership.archived_ = false
                }
                "muted" -> membership.muted_ = value
                "archived" -> {
                    membership.archived_ = value
                    if (value) membership.pinned_ = false
                }
                else -> return@dataResult false
            }
            membership.update()
            true
        }

    suspend fun delete(conversationId: Long, userId: Long): Boolean =
        TGate.dataResult(default = false) {
            val conversation = Conversation.tms.all().firstOrNull { it._id_ == conversationId } ?: return@dataResult false
            if (conversation.createdBy_._id_ != userId) return@dataResult false

            val messages = Message.tms.all().filter { it.conversation_._id_ == conversationId }
            val messageIds = messages.map { it._id_ }.toSet()
            MessageReaction.tms.all().filter { it.message_._id_ in messageIds }
                .forEach { MessageReaction.tms.delete(it) }
            val attachments = MessageAttachment.tms.all().filter { it.message_._id_ in messageIds }
            val mediaIds = attachments.map { it.media_._id_ }.toSet()
            attachments.forEach { MessageAttachment.tms.delete(it) }
            mediaIds.forEach { MediaService.deleteIfUnreferenced(it) }
            messages.forEach { Message.tms.delete(it) }
            ConversationMember.tms.all()
                .filter { it.conversation_._id_ == conversationId }
                .forEach { ConversationMember.tms.delete(it) }
            Conversation.tms.delete(conversation)
            true
        }

    context(TmsScope)
    private fun conversationJson(conversation: Conversation, membership: ConversationMember): JsonObject {
        val title = if (conversation.kind_ == ConversationType.DIRECT) {
            ConversationMember.tms.all()
                .firstOrNull {
                    it.conversation_._id_ == conversation._id_ && it.user_._id_ != membership.user_._id_
                }
                ?.user_?.name_ ?: conversation.title_
        } else {
            conversation.title_
        }

        return buildJsonObject {
            put("id", JsonPrimitive(conversation._id_))
            put("title", JsonPrimitive(title))
            put("unread", JsonPrimitive(unreadCount(conversation._id_, membership)))
            put("pinned", JsonPrimitive(membership.pinned_))
            put("muted", JsonPrimitive(membership.muted_))
            put("archived", JsonPrimitive(membership.archived_))
        }
    }

    context(TmsScope)
    private fun unreadCount(conversationId: Long, membership: ConversationMember): Int {
        val lastRead = if (membership.lastReadAt.exists()) {
            membership.lastReadAt_.toInstant(TimeZone.UTC)
        } else {
            membership.joinedAt_.toInstant(TimeZone.UTC)
        }
        return Message.tms.all().count { message ->
            message.conversation_._id_ == conversationId &&
                message.author_._id_ != membership.user_._id_ &&
                !message.deletedAt.exists() &&
                message.createdAt_.toInstant(TimeZone.UTC) > lastRead
        }
    }

    context(TmsScope)
    private fun memberFor(conversationId: Long, userId: Long): ConversationMember? =
        ConversationMember.tms.all().firstOrNull {
            it.conversation_._id_ == conversationId && it.user_._id_ == userId
        }

    context(TmsScope)
    private fun addMemberRecord(conversation: Conversation, user: User) {
        val member = ConversationMember()
        member.conversation_ = conversation
        member.user_ = user
        member.joinedAt_ = now()
        ConversationMember.tms.save(member)
    }

    private fun now() = Clock.System.now().toLocalDateTime(TimeZone.UTC)
}