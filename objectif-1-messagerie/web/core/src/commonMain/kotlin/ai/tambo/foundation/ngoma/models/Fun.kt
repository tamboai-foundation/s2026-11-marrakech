import ai.tambo.foundation.ngoma.NGomaCore
import ai.tambo.foundation.ngoma.models.Account
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.PostComment


fun createPost(
    authorId: String,
    caption: String,
    mediaUrl: String,
    mediaType: String,
    time: Double
): Double {
    val author = Account().apply {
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
    comment.author_ = Account().apply { id_ = authorId.toLong() }
    comment.text_ = text
    comment.time_ = time.toLong()
    comment.parentId_ = parentId.toLong()
    comment.isave()
    return comment.id_.toDouble()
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
