@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

/** A comment on a post, optionally replying to another comment. */
class PostComment : TModel<PostComment>() {
    var post = ModelField(Post::class)
    var author = ModelField(User::class)
    var text = TextField().default("")
    var parent = ModelField(PostComment::class).nullable()
    var createdAt = TimeField()
    var editedAt = TimeField().nullable()
    var deletedAt = TimeField().nullable()

    @TMignore var post_ by post
    @TMignore var author_ by author
    @TMignore var text_ by text
    @TMignore var parent_ by parent
    @TMignore var createdAt_ by createdAt
    @TMignore var editedAt_ by editedAt
    @TMignore var deletedAt_ by deletedAt

    companion object { val tms by lazy { Tms(PostComment::class) } }
}
