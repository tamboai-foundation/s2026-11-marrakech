package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.ListField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class PostComment : TModel<PostComment>() {
    var post = ModelField(Post::class)
    var author = ModelField(Account::class)
    var text = TextField()
    var time = IntField()
    var parentId = IntField().default(0L)
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)
    var likes = ListField(Account::class)

    @TMignore var post_ by post
    @TMignore var author_ by author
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
