@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

/** A publication written by a user, optionally referencing a media file. */
class Post : TModel<Post>() {
    var author = ModelField(User::class)
    var media = ModelField(Media::class).nullable()
    var caption = TextField().default("")

    var createdAt = TimeField()
    var editedAt = TimeField().nullable()
    var deletedAt = TimeField().nullable()

    @TMignore var author_ by author
    @TMignore var media_ by media
    @TMignore var caption_ by caption
    @TMignore var createdAt_ by createdAt
    @TMignore var editedAt_ by editedAt
    @TMignore var deletedAt_ by deletedAt

    companion object { val tms by lazy { Tms(Post::class) } }
}
