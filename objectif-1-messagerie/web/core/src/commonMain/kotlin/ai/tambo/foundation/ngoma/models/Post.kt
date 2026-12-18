package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

class Post : TModel<Post>() {
    var author = ModelField(User::class)


    companion object {
        val tms by lazy { Tms(Post::class) }
    }
}