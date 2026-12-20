@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.media.*
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class Type : TModel<Type>() {

    var file = FileField()
    var doc = DocField()
    var video = VideoField()
    var img = ImageField()
    var audio = AudioField()

    @TMignore var file_ by file
    @TMignore var doc_ by doc
    @TMignore var video_ by video
    @TMignore var img_ by img
    @TMignore var audio_ by audio

    companion object {
        val tms by lazy { Tms(Type::class) }
    }
}
