package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Traduction de types.ts : export type PostComment = { id, postId, authorId, text, time,
// parentId?, edited?, deleted?, likes }
class PostComment : TModel<PostComment>() {

    var postId = IntField().default(0L)
    var authorId = IntField().default(0L)
    var text = TextField().default("")
    var time = IntField().default(0L)
    var parentId = IntField().default(0L)
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)
    var likes = TextField().default("[]")

    @TMignore var postId_ by postId
    @TMignore var authorId_ by authorId
    @TMignore var text_ by text
    @TMignore var time_ by time
    @TMignore var parentId_ by parentId
    @TMignore var edited_ by edited
    @TMignore var deleted_ by deleted
    @TMignore var likes_ by likes

    companion object {
        val tms by lazy { Tms(PostComment::class) }
    }
}
