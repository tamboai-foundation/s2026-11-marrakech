package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Traduction de types.ts : export type Post = { id, authorId, caption, mediaUrl, mediaType?,
// time, edited?, likes }
// `likes` est stocké en JSON (`[1,2,3]`) pour rester identique à l'interface.
class Post : TModel<Post>() {

    var authorId = IntField().default(0L)
    var caption = TextField().default("")
    var mediaUrl = TextField().default("")
    var mediaType = TextField().default("")
    var time = IntField().default(0L)
    var edited = BoolField().default(false)
    var likes = TextField().default("[]")

    @TMignore var authorId_ by authorId
    @TMignore var caption_ by caption
    @TMignore var mediaUrl_ by mediaUrl
    @TMignore var mediaType_ by mediaType
    @TMignore var time_ by time
    @TMignore var edited_ by edited
    @TMignore var likes_ by likes

    companion object {
        val tms by lazy { Tms(Post::class) }
    }
}
