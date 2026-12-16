@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.PostComment
import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.Message
import ai.tambo.tmodeler.ms.ext.filter
import ai.tambo.tmodeler.ms.ext.lazy
import ai.tambo.tmodeler.tmodelerInit
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * Point d'entrée Kotlin/Wasm : seulement l'initialisation de TModeler et un exemple de modèle (Note).
 * Les ids transitent en nombres JS ; le contenu est renvoyé en JSON (String).
 */
object NGomaCore {
    // Incrémenter pour repartir d'une base vide dans tous les navigateurs.
    const val DB_VERSION = 2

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
    fun postCount(): Double =
    Post.tms.with(Post()).lazy().filter().coreBuild().size.toDouble()
    private fun escapeJson(value: String): String =
    value.replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")

fun postsJson(): String {
    val posts = Post.tms.with(Post()).lazy().filter().coreBuild()

    return posts.joinToString(prefix = "[", postfix = "]") { post ->
        """{"id":${post.id_},"authorId":${post.author_.id_},"caption":"${escapeJson(post.caption_)}","mediaUrl":"${escapeJson(post.mediaUrl_)}","mediaType":"${escapeJson(post.mediaType_)}","time":${post.time_},"edited":${post.edited_},"deleted":${post.deleted_},"likes":[${post.likes_.joinToString(",") { it.id_.toString() }}]}"""
    }
}

fun createUser(id: String, username: String): Double {
    val user = User().apply {
        id_ = id.toLongOrNull() ?: 1L
        username_ = username
        joinedAt_ = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
        isave()
    }
    return user.id_.toDouble()
}

fun createMessage(conversationId: String, authorId: String, text: String, time: Double): Double {
    val conversation = Conversation().apply { id_ = conversationId.toLongOrNull() ?: 1L }
    val author = User().apply { id_ = authorId.toLongOrNull() ?: 1L }
    val message = Message().apply {
        conversation_ = conversation
        author_ = author
        text_ = text
        time_ = time.toLong()
        isave()
    }
    return message.id_.toDouble()
}

fun messagesJson(): String {
    val messages = Message.tms.with(Message()).lazy().filter().coreBuild()
    return messages.joinToString(prefix = "[", postfix = "]") { message ->
        """{"id":${message.id_},"conversationId":${message.conversation_.id_},"authorId":${message.author_.id_},"text":"${escapeJson(message.text_)}","time":${message.time_},"edited":${message.edited_},"deleted":${message.deleted_},"reactions":{}}"""
    }
}

fun updateMessage(id: Double, authorId: String, text: String): Boolean {
    val message = Message.tms.with(Message()).lazy().filter().coreBuild().find { it.id_ == id.toLong() } ?: return false
    if (message.author_.id_ != authorId.toLongOrNull()) return false
    message.text_ = text
    message.edited_ = true
    message.isave()
    return true
}

fun deleteMessage(id: Double, authorId: String): Boolean {
    val message = Message.tms.with(Message()).lazy().filter().coreBuild().find { it.id_ == id.toLong() } ?: return false
    if (message.author_.id_ != authorId.toLongOrNull()) return false
    message.text_ = ""
    message.deleted_ = true
    message.isave()
    return true
}
fun commentsJson(): String {
    val comments =
        PostComment.tms.with(PostComment()).lazy().filter().coreBuild()

    return comments.joinToString(prefix = "[", postfix = "]") { comment ->
        """{"id":${comment.id_},"postId":${comment.post_.id_},"authorId":${comment.author_.id_},"text":"${escapeJson(comment.text_)}","time":${comment.time_},"parentId":${comment.parentId_},"edited":${comment.edited_},"deleted":${comment.deleted_},"likes":[${comment.likes_.joinToString(",") { it.id_.toString() }}]}"""
    }
}
fun createPost(
    authorId: String,
    caption: String,
    mediaUrl: String,
    mediaType: String,
    time: Double
): Double {
    val author = User().apply {
        id_ = authorId.toLong()
        username_ = "Utilisateur $authorId"
        isave()
    }
    val post = Post().apply {
        author_ = author
        caption_ = caption
        mediaUrl_ = mediaUrl
        mediaType_ = mediaType
        time_ = time.toLong()
        isave()
    }
    return post.id_.toDouble()
}

fun createPostComment(
    postId: String,
    authorId: String,
    text: String,
    time: Double,
    parentId: Double
): Double {
    val comment = PostComment()
    comment.post_ = Post().apply { id_ = postId.toLong() }
    comment.author_ = User().apply { id_ = authorId.toLong() }
    comment.text_ = text
    comment.time_ = time.toLong()
    comment.parentId_ = parentId.toLong()
    comment.isave()
    return comment.id_.toDouble()
}

fun updatePost(id: Double, authorId: String, caption: String): Boolean {
    val post = Post.tms.with(Post()).lazy().filter().coreBuild().find { it.id_ == id.toLong() } ?: return false
    if (post.author_.id_ != authorId.toLongOrNull()) return false
    post.caption_ = caption
    post.edited_ = true
    post.isave()
    return true
}

fun deletePost(id: Double, authorId: String): Boolean {
    val post = Post.tms.with(Post()).lazy().filter().coreBuild().find { it.id_ == id.toLong() } ?: return false
    if (post.author_.id_ != authorId.toLongOrNull()) return false
    post.deleted_ = true
    post.isave()
    return true
}

fun updateComment(id: Double, authorId: String, text: String): Boolean {
    val comment = PostComment.tms.with(PostComment()).lazy().filter().coreBuild().find { it.id_ == id.toLong() } ?: return false
    if (comment.author_.id_ != authorId.toLongOrNull()) return false
    comment.text_ = text
    comment.edited_ = true
    comment.isave()
    return true
}

fun deleteComment(id: Double, authorId: String): Boolean {
    val comment = PostComment.tms.with(PostComment()).lazy().filter().coreBuild().find { it.id_ == id.toLong() } ?: return false
    if (comment.author_.id_ != authorId.toLongOrNull()) return false
    comment.deleted_ = true
    comment.isave()
    return true
}
}
@JsExport
@JsName("ngomaCreatePost")
fun ngomaCreatePost(
    authorId: String,
    caption: String,
    mediaUrl: String,
    mediaType: String,
    time: Double
): Double = NGomaCore.createPost(
    authorId,
    caption,
    mediaUrl,
    mediaType,
    time
)
@JsExport
@JsName("ngomaPostCount")
fun ngomaPostCount(): Double = NGomaCore.postCount()

@JsExport
@JsName("ngomaCreatePostComment")
fun ngomaCreatePostComment(
    postId: String,
    authorId: String,
    text: String,
    time: Double,
    parentId: Double
): Double = NGomaCore.createPostComment(
    postId,
    authorId,
    text,
    time,
    parentId
)

@JsExport
@JsName("ngomaUpdatePost")
fun ngomaUpdatePost(id: Double, authorId: String, caption: String): Boolean = NGomaCore.updatePost(id, authorId, caption)

@JsExport
@JsName("ngomaDeletePost")
fun ngomaDeletePost(id: Double, authorId: String): Boolean = NGomaCore.deletePost(id, authorId)

@JsExport
@JsName("ngomaUpdateComment")
fun ngomaUpdateComment(id: Double, authorId: String, text: String): Boolean = NGomaCore.updateComment(id, authorId, text)

@JsExport
@JsName("ngomaDeleteComment")
fun ngomaDeleteComment(id: Double, authorId: String): Boolean = NGomaCore.deleteComment(id, authorId)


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
@JsName("ngomaCreateUser")
fun ngomaCreateUser(id: String, username: String): Double = NGomaCore.createUser(id, username)

@JsExport
@JsName("ngomaCreateMessage")
fun ngomaCreateMessage(conversationId: String, authorId: String, text: String, time: Double): Double =
    NGomaCore.createMessage(conversationId, authorId, text, time)

@JsExport
@JsName("ngomaMessagesJson")
fun ngomaMessagesJson(): String = NGomaCore.messagesJson()

@JsExport
@JsName("ngomaUpdateMessage")
fun ngomaUpdateMessage(id: Double, authorId: String, text: String): Boolean = NGomaCore.updateMessage(id, authorId, text)

@JsExport
@JsName("ngomaDeleteMessage")
fun ngomaDeleteMessage(id: Double, authorId: String): Boolean = NGomaCore.deleteMessage(id, authorId)

@JsExport
@JsName("ngomaNoteCount")
fun ngomaNoteCount(): Double = NGomaCore.noteCount()
@JsExport
@JsName("ngomaPostsJson")
fun ngomaPostsJson(): String = NGomaCore.postsJson()
@JsExport
@JsName("ngomaCommentsJson")
fun ngomaCommentsJson(): String = NGomaCore.commentsJson()
