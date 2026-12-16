package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.ListField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class Post : TModel<Post>() {
    var author = ModelField(Account::class)
    var caption = TextField()
    var mediaUrl = TextField()
    var mediaType = TextField().default("")
    var time = IntField()
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)
    var likes = ListField(Account::class)

    @TMignore var author_ by author
    @TMignore var caption_ by caption
    @TMignore var mediaUrl_ by mediaUrl
    @TMignore var mediaType_ by mediaType
    @TMignore var time_ by time
    @TMignore var edited_ by edited
    @TMignore var deleted_ by deleted
    @TMignore var likes_ by likes

    companion object {
        val tms by lazy { Tms(Post::class) }
    }


}
