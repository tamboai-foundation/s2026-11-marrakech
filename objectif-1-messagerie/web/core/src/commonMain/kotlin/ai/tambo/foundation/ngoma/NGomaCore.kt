@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.foundation.ngoma.services.ConversationService
import ai.tambo.foundation.ngoma.services.MediaService
import ai.tambo.foundation.ngoma.services.MessageService
import ai.tambo.foundation.ngoma.services.PostService
import ai.tambo.foundation.ngoma.services.UserService
import ai.tambo.tmodeler.ms.ext.filter
import ai.tambo.tmodeler.ms.ext.lazy
import ai.tambo.tmodeler.tmodelerInit
import ai.tambo.tmodeler.scheduler.TGate
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.save
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

import ai.tambo.tmodeler.scheduler.TmsScope

private var nextOperationId = 0
private val operationResults = mutableMapOf<Int, String?>()

private fun startOperation(operation: suspend () -> JsonElement): Double {
    val id = ++nextOperationId
    operationResults[id] = null
    TGate.scope.launch {
        operationResults[id] = try {
            Json.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("ok", JsonPrimitive(true))
                    put("value", operation())
                },
            )
        } catch (error: Throwable) {
            Json.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("ok", JsonPrimitive(false))
                    put("error", JsonPrimitive(error.message ?: "TModeler operation failed"))
                },
            )
        }
    }
    return id.toDouble()
}

/**
 * Point d'entrée Kotlin/Wasm : seulement l'initialisation de TModeler et un exemple de modèle (Note).
 * Les ids transitent en nombres JS ; le contenu est renvoyé en JSON (String).
 */
object NGomaCore {
    // Incrémenter pour repartir d'une base vide dans tous les navigateurs.
    const val DB_VERSION = 1

    private var ready = false

    fun init(dbName: String): Boolean {
        if (ready) return true
        registerAllTModels()
        if (!tmodelerInit("$dbName-$DB_VERSION")) return false
        ready = true
        return true
    }

    fun createNote(title: String, content: String): Double {
        val note = Note()
        note.title_ = title
        note.content_ = content
        note.isave()
        return 1.0
    }

    fun noteCount(): Double = Note.tms.with(Note()).lazy().filter().coreBuild().size.toDouble()
}

@JsExport
@JsName("ngomaInit")
fun ngomaInit(dbName: String): Boolean = try {
    NGomaCore.init(dbName)
} catch (_: Throwable) {
    false
}

@JsExport
@JsName("ngomaCreateNote")
fun ngomaCreateNote(title: String, content: String): Double = NGomaCore.createNote(title, content)

@JsExport
@JsName("ngomaNoteCount")
fun ngomaNoteCount(): Double = NGomaCore.noteCount()

@JsExport
@JsName("ngomaCreateUser")
fun ngomaCreateUser(name: String, identifier: String, credential: String): Double =
    startOperation { JsonPrimitive(UserService.create(name, identifier, credential)) }

@JsExport
@JsName("ngomaAuthenticateUser")
fun ngomaAuthenticateUser(identifier: String, credential: String): Double =
    startOperation { JsonPrimitive(UserService.authenticate(identifier, credential)) }

@JsExport
@JsName("ngomaCredentialParameters")
fun ngomaCredentialParameters(identifier: String): Double =
    startOperation { JsonPrimitive(UserService.credentialParameters(identifier)) }

@JsExport
@JsName("ngomaUsers")
fun ngomaUsers(): Double = startOperation { JsonPrimitive(UserService.users()) }

@JsExport
@JsName("ngomaUser")
fun ngomaUser(id: Double): Double = startOperation { JsonPrimitive(UserService.user(id.toLong())) }

@JsExport
@JsName("ngomaUpdateUser")
fun ngomaUpdateUser(id: Double, name: String, bio: String): Double =
    startOperation { JsonPrimitive(UserService.update(id.toLong(), name, bio)) }

@JsExport
@JsName("ngomaDeleteUser")
fun ngomaDeleteUser(id: Double): Double = startOperation { JsonPrimitive(UserService.delete(id.toLong())) }

@JsExport
@JsName("ngomaCreateGroupConversation")
fun ngomaCreateGroupConversation(title: String, creatorId: Double): Double =
    startOperation { JsonPrimitive(ConversationService.createGroup(title, creatorId.toLong())) }

@JsExport
@JsName("ngomaCreateDirectConversation")
fun ngomaCreateDirectConversation(userId: Double, otherUserId: Double): Double =
    startOperation { JsonPrimitive(ConversationService.createDirect(userId.toLong(), otherUserId.toLong())) }

@JsExport
@JsName("ngomaAddConversationMember")
fun ngomaAddConversationMember(conversationId: Double, userId: Double, actorId: Double): Double =
    startOperation { JsonPrimitive(ConversationService.addMember(conversationId.toLong(), userId.toLong(), actorId.toLong())) }

@JsExport
@JsName("ngomaConversations")
fun ngomaConversations(userId: Double): Double =
    startOperation { JsonPrimitive(ConversationService.conversations(userId.toLong())) }

@JsExport
@JsName("ngomaConversation")
fun ngomaConversation(conversationId: Double, userId: Double): Double =
    startOperation { JsonPrimitive(ConversationService.conversation(conversationId.toLong(), userId.toLong())) }

@JsExport
@JsName("ngomaUpdateConversationTitle")
fun ngomaUpdateConversationTitle(conversationId: Double, userId: Double, title: String): Double =
    startOperation { JsonPrimitive(ConversationService.updateTitle(conversationId.toLong(), userId.toLong(), title)) }

@JsExport
@JsName("ngomaMarkConversationRead")
fun ngomaMarkConversationRead(conversationId: Double, userId: Double): Double =
    startOperation { JsonPrimitive(ConversationService.markRead(conversationId.toLong(), userId.toLong())) }

@JsExport
@JsName("ngomaSetConversationPreference")
fun ngomaSetConversationPreference(conversationId: Double, userId: Double, preference: String, value: Boolean): Double =
    startOperation { JsonPrimitive(ConversationService.setPreference(conversationId.toLong(), userId.toLong(), preference, value)) }

@JsExport
@JsName("ngomaDeleteConversation")
fun ngomaDeleteConversation(conversationId: Double, userId: Double): Double =
    startOperation { JsonPrimitive(ConversationService.delete(conversationId.toLong(), userId.toLong())) }

@JsExport
@JsName("ngomaConversationMessages")
fun ngomaConversationMessages(conversationId: Double, userId: Double): Double =
    startOperation { JsonPrimitive(MessageService.messages(conversationId.toLong(), userId.toLong())) }

@JsExport
@JsName("ngomaSendMessage")
fun ngomaSendMessage(conversationId: Double, authorId: Double, text: String, replyToId: Double): Double =
    startOperation { JsonPrimitive(MessageService.send(conversationId.toLong(), authorId.toLong(), text, replyToId.toLong())) }

@JsExport
@JsName("ngomaSendMessageWithAttachment")
fun ngomaSendMessageWithAttachment(
    conversationId: Double,
    authorId: Double,
    text: String,
    replyToId: Double,
    filename: String,
    mimeType: String,
    bytesJson: String,
): Double = startOperation {
    JsonPrimitive(
        MessageService.sendWithAttachment(
            conversationId.toLong(),
            authorId.toLong(),
            text,
            replyToId.toLong(),
            filename,
            mimeType,
            bytesJson,
        ),
    )
}

@JsExport
@JsName("ngomaReadMedia")
fun ngomaReadMedia(mediaId: Double, userId: Double): Double =
    startOperation { JsonPrimitive(MediaService.read(mediaId.toLong(), userId.toLong())) }

@JsExport
@JsName("ngomaEditMessage")
fun ngomaEditMessage(messageId: Double, authorId: Double, text: String): Double =
    startOperation { JsonPrimitive(MessageService.edit(messageId.toLong(), authorId.toLong(), text)) }

@JsExport
@JsName("ngomaDeleteMessage")
fun ngomaDeleteMessage(messageId: Double, authorId: Double): Double =
    startOperation { JsonPrimitive(MessageService.delete(messageId.toLong(), authorId.toLong())) }

@JsExport
@JsName("ngomaToggleMessageReaction")
fun ngomaToggleMessageReaction(messageId: Double, userId: Double, emoji: String): Double =
    startOperation { JsonPrimitive(MessageService.toggleReaction(messageId.toLong(), userId.toLong(), emoji)) }

@JsExport
@JsName("ngomaPosts")
fun ngomaPosts(viewerId: Double): Double =
    startOperation { JsonPrimitive(PostService.posts(viewerId.toLong())) }

@JsExport
@JsName("ngomaUserPosts")
fun ngomaUserPosts(userId: Double, viewerId: Double): Double =
    startOperation { JsonPrimitive(PostService.userPosts(userId.toLong(), viewerId.toLong())) }

@JsExport
@JsName("ngomaPublishPost")
fun ngomaPublishPost(authorId: Double, caption: String): Double =
    startOperation { JsonPrimitive(PostService.publish(authorId.toLong(), caption)) }

@JsExport
@JsName("ngomaPublishPostWithMedia")
fun ngomaPublishPostWithMedia(
    authorId: Double,
    caption: String,
    filename: String,
    mimeType: String,
    bytesJson: String,
): Double = startOperation {
    JsonPrimitive(PostService.publish(authorId.toLong(), caption, filename, mimeType, bytesJson))
}

@JsExport
@JsName("ngomaEditPost")
fun ngomaEditPost(postId: Double, authorId: Double, caption: String): Double =
    startOperation { JsonPrimitive(PostService.edit(postId.toLong(), authorId.toLong(), caption)) }

@JsExport
@JsName("ngomaDeletePost")
fun ngomaDeletePost(postId: Double, authorId: Double): Double =
    startOperation { JsonPrimitive(PostService.delete(postId.toLong(), authorId.toLong())) }

@JsExport
@JsName("ngomaTogglePostLike")
fun ngomaTogglePostLike(postId: Double, userId: Double): Double =
    startOperation { JsonPrimitive(PostService.toggleLike(postId.toLong(), userId.toLong())) }

@JsExport
@JsName("ngomaPostComments")
fun ngomaPostComments(postId: Double, viewerId: Double): Double =
    startOperation { JsonPrimitive(PostService.comments(postId.toLong(), viewerId.toLong())) }

@JsExport
@JsName("ngomaAddPostComment")
fun ngomaAddPostComment(postId: Double, authorId: Double, text: String, parentId: Double): Double =
    startOperation { JsonPrimitive(PostService.addComment(postId.toLong(), authorId.toLong(), text, parentId.toLong())) }

@JsExport
@JsName("ngomaEditPostComment")
fun ngomaEditPostComment(commentId: Double, authorId: Double, text: String): Double =
    startOperation { JsonPrimitive(PostService.editComment(commentId.toLong(), authorId.toLong(), text)) }

@JsExport
@JsName("ngomaDeletePostComment")
fun ngomaDeletePostComment(commentId: Double, authorId: Double): Double =
    startOperation { JsonPrimitive(PostService.deleteComment(commentId.toLong(), authorId.toLong())) }

@JsExport
@JsName("ngomaTogglePostCommentLike")
fun ngomaTogglePostCommentLike(commentId: Double, userId: Double): Double =
    startOperation { JsonPrimitive(PostService.toggleCommentLike(commentId.toLong(), userId.toLong())) }

@JsExport
@JsName("ngomaOperationResult")
fun ngomaOperationResult(id: Double): String {
    val operationId = id.toInt()
    if (!operationResults.containsKey(operationId)) return ""
    val result = operationResults[operationId] ?: return ""
    operationResults.remove(operationId)
    return result
}
