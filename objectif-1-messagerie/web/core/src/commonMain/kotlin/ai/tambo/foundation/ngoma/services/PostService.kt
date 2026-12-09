package ai.tambo.foundation.ngoma.services

import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.PostComment
import ai.tambo.foundation.ngoma.models.PostCommentLike
import ai.tambo.foundation.ngoma.models.PostLike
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

object PostService {
    private const val MAX_CAPTION_LENGTH = 5_000
    private const val MAX_COMMENT_LENGTH = 2_000

    suspend fun posts(viewerId: Long): String =
        TGate.dataResult(default = "[]") {
            if (User.tms.get(viewerId) == null) return@dataResult "[]"
            val activePosts = Post.tms.all()
                .filter { !it.deletedAt.exists() }
                .sortedByDescending { it.createdAt_.toInstant(TimeZone.UTC).toEpochMilliseconds() }
            encodePosts(activePosts)
        }

    suspend fun userPosts(userId: Long, viewerId: Long): String =
        TGate.dataResult(default = "[]") {
            if (User.tms.get(viewerId) == null || User.tms.get(userId) == null) return@dataResult "[]"
            val activePosts = Post.tms.all()
                .filter { it.author_._id_ == userId && !it.deletedAt.exists() }
                .sortedByDescending { it.createdAt_.toInstant(TimeZone.UTC).toEpochMilliseconds() }
            encodePosts(activePosts)
        }

    suspend fun publish(
        authorId: Long,
        caption: String,
        filename: String = "",
        mimeType: String = "",
        bytesJson: String = "",
    ): Long {
        val cleanCaption = caption.trim()
        val hasMedia = filename.isNotBlank() || mimeType.isNotBlank() || bytesJson.isNotBlank()
        if (cleanCaption.length > MAX_CAPTION_LENGTH || (!hasMedia && cleanCaption.isEmpty())) return 0

        val mediaInput = if (hasMedia) {
            val cleanFilename = MediaService.cleanFilename(filename) ?: return 0
            val cleanMimeType = mimeType.trim().lowercase()
            if (!cleanMimeType.startsWith("image/") && !cleanMimeType.startsWith("video/")) return 0
            val bytes = MediaService.decodeBytes(bytesJson)?.takeIf { it.isNotEmpty() } ?: return 0
            Triple(cleanFilename, cleanMimeType, bytes)
        } else {
            null
        }

        return TGate.dataResult(default = 0L) {
            val author = User.tms.get(authorId) ?: return@dataResult 0L
            val media = mediaInput?.let { (name, type, bytes) ->
                MediaService.create(authorId, name, type, bytes) ?: return@dataResult 0L
            }
            val post = Post()
            try {
                post.author_ = author
                if (media != null) post.media_ = media
                post.caption_ = cleanCaption
                post.createdAt_ = now()
                Post.tms.save(post)
                post._id_
            } catch (error: Throwable) {
                if (media != null) MediaService.deleteIfUnreferenced(media._id_)
                throw error
            }
        }
    }

    suspend fun edit(postId: Long, authorId: Long, caption: String): Boolean {
        val cleanCaption = caption.trim()
        if (cleanCaption.length > MAX_CAPTION_LENGTH) return false

        return TGate.dataResult(default = false) {
            val post = Post.tms.get(postId) ?: return@dataResult false
            if (post.author_._id_ != authorId || post.deletedAt.exists()) return@dataResult false
            if (cleanCaption.isEmpty() && !post.media.exists()) return@dataResult false
            post.caption_ = cleanCaption
            post.editedAt_ = now()
            post.update()
            true
        }
    }

    suspend fun delete(postId: Long, authorId: Long): Boolean =
        TGate.dataResult(default = false) {
            val post = Post.tms.get(postId) ?: return@dataResult false
            if (post.author_._id_ != authorId || post.deletedAt.exists()) return@dataResult false
            val deletedAt = now()
            post.deletedAt_ = deletedAt
            post.update()

            PostLike.tms.all().filter { it.post_._id_ == postId }
                .forEach { PostLike.tms.delete(it) }
            val comments = PostComment.tms.all().filter { it.post_._id_ == postId }
            val commentIds = comments.map { it._id_ }.toSet()
            PostCommentLike.tms.all().filter { it.comment_._id_ in commentIds }
                .forEach { PostCommentLike.tms.delete(it) }
            comments.forEach {
                it.text_ = ""
                it.deletedAt_ = deletedAt
                it.update()
            }
            true
        }

    suspend fun toggleLike(postId: Long, userId: Long): Boolean =
        TGate.dataResult(default = false) {
            val post = Post.tms.get(postId) ?: return@dataResult false
            val user = User.tms.get(userId) ?: return@dataResult false
            if (post.deletedAt.exists()) return@dataResult false

            val existing = PostLike.tms.all().firstOrNull {
                it.post_._id_ == postId && it.user_._id_ == userId
            }
            if (existing != null) {
                PostLike.tms.delete(existing)
            } else {
                val like = PostLike()
                like.post_ = post
                like.user_ = user
                like.createdAt_ = now()
                PostLike.tms.save(like)
            }
            true
        }

    suspend fun comments(postId: Long, viewerId: Long): String =
        TGate.dataResult(default = "[]") {
            val post = Post.tms.get(postId) ?: return@dataResult "[]"
            if (User.tms.get(viewerId) == null || post.deletedAt.exists()) return@dataResult "[]"
            val postComments = PostComment.tms.all()
                .filter { it.post_._id_ == postId }
                .sortedBy { it.createdAt_.toInstant(TimeZone.UTC).toEpochMilliseconds() }
            Json.encodeToString(
                JsonArray.serializer(),
                buildJsonArray { postComments.forEach { add(commentJson(it)) } },
            )
        }

    suspend fun addComment(postId: Long, authorId: Long, text: String, parentId: Long = 0): Long {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || cleanText.length > MAX_COMMENT_LENGTH) return 0

        return TGate.dataResult(default = 0L) {
            val post = Post.tms.get(postId) ?: return@dataResult 0L
            val author = User.tms.get(authorId) ?: return@dataResult 0L
            if (post.deletedAt.exists()) return@dataResult 0L
            val parent = if (parentId > 0) {
                PostComment.tms.get(parentId)?.takeIf {
                    it.post_._id_ == postId && !it.deletedAt.exists() && !it.parent.exists()
                } ?: return@dataResult 0L
            } else {
                null
            }

            val comment = PostComment()
            comment.post_ = post
            comment.author_ = author
            comment.text_ = cleanText
            comment.createdAt_ = now()
            if (parent != null) comment.parent_ = parent
            PostComment.tms.save(comment)
            comment._id_
        }
    }

    suspend fun editComment(commentId: Long, authorId: Long, text: String): Boolean {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || cleanText.length > MAX_COMMENT_LENGTH) return false

        return TGate.dataResult(default = false) {
            val comment = PostComment.tms.get(commentId) ?: return@dataResult false
            if (comment.author_._id_ != authorId || comment.deletedAt.exists()) return@dataResult false
            if (comment.post_.deletedAt.exists()) return@dataResult false
            comment.text_ = cleanText
            comment.editedAt_ = now()
            comment.update()
            true
        }
    }

    suspend fun deleteComment(commentId: Long, authorId: Long): Boolean =
        TGate.dataResult(default = false) {
            val comment = PostComment.tms.get(commentId) ?: return@dataResult false
            if (comment.author_._id_ != authorId || comment.deletedAt.exists()) return@dataResult false
            comment.text_ = ""
            comment.deletedAt_ = now()
            comment.update()
            PostCommentLike.tms.all().filter { it.comment_._id_ == commentId }
                .forEach { PostCommentLike.tms.delete(it) }
            true
        }

    suspend fun toggleCommentLike(commentId: Long, userId: Long): Boolean =
        TGate.dataResult(default = false) {
            val comment = PostComment.tms.get(commentId) ?: return@dataResult false
            val user = User.tms.get(userId) ?: return@dataResult false
            if (comment.deletedAt.exists() || comment.post_.deletedAt.exists()) return@dataResult false

            val existing = PostCommentLike.tms.all().firstOrNull {
                it.comment_._id_ == commentId && it.user_._id_ == userId
            }
            if (existing != null) {
                PostCommentLike.tms.delete(existing)
            } else {
                val like = PostCommentLike()
                like.comment_ = comment
                like.user_ = user
                like.createdAt_ = now()
                PostCommentLike.tms.save(like)
            }
            true
        }

    context(TmsScope)
    private fun encodePosts(posts: List<Post>): String = Json.encodeToString(
        JsonArray.serializer(),
        buildJsonArray { posts.forEach { add(postJson(it)) } },
    )

    context(TmsScope)
    private fun postJson(post: Post): JsonObject {
        val media = if (post.media.exists()) post.media_ else null
        val likes = PostLike.tms.all().filter { it.post_._id_ == post._id_ }
            .map { it.user_._id_ }.distinct()
        return buildJsonObject {
            put("id", JsonPrimitive(post._id_))
            put("authorId", JsonPrimitive(post.author_._id_))
            put("caption", JsonPrimitive(post.caption_))
            put("mediaUrl", JsonPrimitive(""))
            if (media != null) {
                put("mediaId", JsonPrimitive(media._id_))
                put("mediaType", JsonPrimitive(media.kind_.name.lowercase()))
            }
            put("time", JsonPrimitive(post.createdAt_.toInstant(TimeZone.UTC).toEpochMilliseconds()))
            put("edited", JsonPrimitive(post.editedAt.exists()))
            put("likes", buildJsonArray { likes.forEach { add(JsonPrimitive(it)) } })
        }
    }

    context(TmsScope)
    private fun commentJson(comment: PostComment): JsonObject {
        val deleted = comment.deletedAt.exists()
        val likes = if (deleted) emptyList() else PostCommentLike.tms.all()
            .filter { it.comment_._id_ == comment._id_ }
            .map { it.user_._id_ }.distinct()
        return buildJsonObject {
            put("id", JsonPrimitive(comment._id_))
            put("postId", JsonPrimitive(comment.post_._id_))
            put("authorId", JsonPrimitive(comment.author_._id_))
            put("text", JsonPrimitive(if (deleted) "" else comment.text_))
            put("time", JsonPrimitive(comment.createdAt_.toInstant(TimeZone.UTC).toEpochMilliseconds()))
            if (comment.parent.exists()) put("parentId", JsonPrimitive(comment.parent_._id_))
            put("edited", JsonPrimitive(comment.editedAt.exists()))
            put("deleted", JsonPrimitive(deleted))
            put("likes", buildJsonArray { likes.forEach { add(JsonPrimitive(it)) } })
        }
    }

    private fun now() = Clock.System.now().toLocalDateTime(TimeZone.UTC)
}