@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.Message
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.PostComment
import ai.tambo.foundation.ngoma.models.Session
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.ms.ext.filter
import ai.tambo.tmodeler.ms.ext.lazy
import ai.tambo.tmodeler.tmodelerInit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/** Kotlin/Wasm TModeler boundary. App records use stable numeric local ids; relationship ids are explicit. */
object NGomaCore {
    const val DB_VERSION = 2
    private var ready = false

    fun init(dbName: String): Boolean {
        if (ready) return true
        registerAllTModels()
        if (!tmodelerInit("$dbName-$DB_VERSION")) return false
        ready = true
        return true
    }

    private fun users() = User.tms.with(User()).lazy().filter().coreBuild()
    private fun conversations() = Conversation.tms.with(Conversation()).lazy().filter().coreBuild()
    private fun messages() = Message.tms.with(Message()).lazy().filter().coreBuild()
    private fun posts() = Post.tms.with(Post()).lazy().filter().coreBuild()
    private fun comments() = PostComment.tms.with(PostComment()).lazy().filter().coreBuild()
    private fun sessions() = Session.tms.with(Session()).lazy().filter().coreBuild()

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull ?: ""
    private fun JsonObject.num(key: String) = this[key]?.jsonPrimitive?.longOrNull ?: 0L
    private fun JsonObject.flag(key: String) = this[key]?.jsonPrimitive?.booleanOrNull ?: false
    private fun text(value: String) = JsonPrimitive(value)
    private fun number(value: Long) = JsonPrimitive(value)
    private fun flag(value: Boolean) = JsonPrimitive(value)
    private fun array(items: List<JsonObject>) = buildJsonArray { items.forEach { add(it) } }.toString()

    private fun userJson(x: User) = buildJsonObject {
        put("id", number(x._id_)); put("name", text(x.name_)); put("identifier", text(x.identifier_))
        put("passwordSalt", text(x.passwordSalt_)); put("passwordHash", text(x.passwordHash_)); put("bio", text(x.bio_))
        put("joinedAt", number(x.joinedAt_))
    }
    private fun conversationJson(x: Conversation) = buildJsonObject {
        put("id", number(x._id_)); put("title", text(x.title_)); put("ownerId", number(x.ownerId_)); put("unread", number(x.unread_))
        put("pinned", flag(x.pinned_)); put("muted", flag(x.muted_)); put("archived", flag(x.archived_))
    }
    private fun messageJson(x: Message) = buildJsonObject {
        put("id", number(x._id_)); put("conversationId", number(x.conversationId_)); put("authorId", number(x.authorId_))
        put("text", text(x.text_)); put("time", number(x.time_)); put("replyToId", number(x.replyToId_)); put("attachment", text(x.attachment_))
        put("reactions", runCatching { Json.parseToJsonElement(x.reactions_) }.getOrElse { JsonObject(emptyMap()) })
        put("edited", flag(x.edited_)); put("deleted", flag(x.deleted_))
    }
    private fun postJson(x: Post) = buildJsonObject {
        put("id", number(x._id_)); put("authorId", number(x.authorId_)); put("caption", text(x.caption_)); put("mediaUrl", text(x.mediaUrl_))
        put("mediaType", text(x.mediaType_)); put("time", number(x.time_)); put("edited", flag(x.edited_))
        put("likes", runCatching { Json.parseToJsonElement(x.likes_) }.getOrElse { JsonArray(emptyList()) })
    }
    private fun commentJson(x: PostComment) = buildJsonObject {
        put("id", number(x._id_)); put("postId", number(x.postId_)); put("authorId", number(x.authorId_)); put("text", text(x.text_))
        put("time", number(x.time_)); put("parentId", number(x.parentId_)); put("edited", flag(x.edited_))
        put("deleted", flag(x.deleted_)); put("likes", runCatching { Json.parseToJsonElement(x.likes_) }.getOrElse { JsonArray(emptyList()) })
    }

    fun read(kind: String): String = when (kind) {
        "users" -> array(users().filter { it.deleted_ != "true" }.map(::userJson))
        "conversations" -> array(conversations().filter { !it.deleted_ }.map(::conversationJson))
        "messages" -> array(messages().map(::messageJson))
        "posts" -> array(posts().filter { !it.deleted_ }.map(::postJson))
        "comments" -> array(comments().map(::commentJson))
        else -> "[]"
    }

    fun write(kind: String, payload: String): Double {
        val d = Json.parseToJsonElement(payload).jsonObject
        val id = d.num("id")
        when (kind) {
            "users" -> {
                val x = users().firstOrNull { it._id_ == id && id > 0L } ?: User()
                x.name_ = d.str("name"); x.identifier_ = d.str("identifier"); x.passwordSalt_ = d.str("passwordSalt")
                x.passwordHash_ = d.str("passwordHash"); x.bio_ = d.str("bio"); x.joinedAt_ = d.num("joinedAt")
                x.deleted_ = "false"; x.isave(); return x._id_.toDouble()
            }
            "conversations" -> {
                val x = conversations().firstOrNull { it._id_ == id && id > 0L } ?: Conversation()
                x.title_ = d.str("title"); x.ownerId_ = d.num("ownerId"); x.unread_ = d.num("unread")
                x.pinned_ = d.flag("pinned"); x.muted_ = d.flag("muted"); x.archived_ = d.flag("archived"); x.deleted_ = false
                x.isave(); return x._id_.toDouble()
            }
            "messages" -> {
                val x = messages().firstOrNull { it._id_ == id && id > 0L } ?: Message()
                x.conversationId_ = d.num("conversationId"); x.authorId_ = d.num("authorId"); x.text_ = d.str("text")
                x.time_ = d.num("time"); x.replyToId_ = d.num("replyToId"); x.attachment_ = d.str("attachment")
                x.reactions_ = d["reactions"]?.toString() ?: "{}"; x.edited_ = d.flag("edited"); x.deleted_ = d.flag("deleted")
                x.isave(); return x._id_.toDouble()
            }
            "posts" -> {
                val x = posts().firstOrNull { it._id_ == id && id > 0L } ?: Post()
                x.authorId_ = d.num("authorId"); x.caption_ = d.str("caption"); x.mediaUrl_ = d.str("mediaUrl"); x.mediaType_ = d.str("mediaType")
                x.time_ = d.num("time"); x.edited_ = d.flag("edited"); x.likes_ = d["likes"]?.toString() ?: "[]"; x.deleted_ = false
                x.isave(); return x._id_.toDouble()
            }
            "comments" -> {
                val x = comments().firstOrNull { it._id_ == id && id > 0L } ?: PostComment()
                x.postId_ = d.num("postId"); x.authorId_ = d.num("authorId"); x.text_ = d.str("text"); x.time_ = d.num("time")
                x.parentId_ = d.num("parentId"); x.edited_ = d.flag("edited"); x.deleted_ = d.flag("deleted"); x.likes_ = d["likes"]?.toString() ?: "[]"
                x.isave(); return x._id_.toDouble()
            }
        }
        return 0.0
    }

    fun delete(kind: String, id: Double): Boolean {
        val key = id.toLong()
        when (kind) {
            "users" -> users().firstOrNull { it._id_ == key }?.let { it.deleted_ = "true"; it.isave(); return true }
            "conversations" -> conversations().firstOrNull { it._id_ == key }?.let { it.deleted_ = true; it.isave(); return true }
            "messages" -> messages().firstOrNull { it._id_ == key }?.let { it.deleted_ = true; it.text_ = ""; it.isave(); return true }
            "posts" -> posts().firstOrNull { it._id_ == key }?.let { it.deleted_ = true; it.isave(); return true }
            "comments" -> comments().firstOrNull { it._id_ == key }?.let { it.deleted_ = true; it.text_ = ""; it.isave(); return true }
        }
        return false
    }

    fun currentUser(): Double = sessions().firstOrNull()?._id_?.let { sessions().firstOrNull()?.userId_?.toDouble() } ?: 0.0
    fun setCurrentUser(id: Double) {
        val x = sessions().firstOrNull() ?: Session()
        x.userId_ = id.toLong(); x.isave()
    }
}

@JsExport @JsName("ngomaInit") fun ngomaInit(dbName: String): Boolean = try { NGomaCore.init(dbName) } catch (_: Throwable) { false }
@JsExport @JsName("ngomaRead") fun ngomaRead(kind: String): String = try { NGomaCore.read(kind) } catch (_: Throwable) { "[]" }
@JsExport @JsName("ngomaWrite") fun ngomaWrite(kind: String, payload: String): Double = try { NGomaCore.write(kind, payload) } catch (_: Throwable) { 0.0 }
@JsExport @JsName("ngomaDelete") fun ngomaDelete(kind: String, id: Double): Boolean = try { NGomaCore.delete(kind, id) } catch (_: Throwable) { false }
@JsExport @JsName("ngomaCurrentUser") fun ngomaCurrentUser(): Double = try { NGomaCore.currentUser() } catch (_: Throwable) { 0.0 }
@JsExport @JsName("ngomaSetCurrentUser") fun ngomaSetCurrentUser(id: Double) { NGomaCore.setCurrentUser(id) }
