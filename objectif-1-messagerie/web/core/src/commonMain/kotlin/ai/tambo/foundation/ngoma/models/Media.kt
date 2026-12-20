@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.media.FileField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms


enum class MediaType {
    IMAGE, VIDEO, DOCUMENT
}

class Media : TModel<Media>() {

    var owner = ModelField(User::class)
    var file = FileField()
    var kind = EnumField(MediaType.values()).nullable()

    var filename = TextField().default("")
    var mimeType = TextField().default("")
    var size = IntField().default(0)
    var path = TextField().default("")

    var createdAt = TimeField()

    @TMignore
    var owner_ by owner

    @TMignore
    var file_ by file

    @TMignore
    var kind_ by kind

    @TMignore
    var filename_ by filename

    @TMignore
    var mimeType_ by mimeType

    @TMignore
    var size_ by size

    @TMignore
    var path_ by path

    @TMignore
    var createdAt_ by createdAt

    companion object {
        val tms by lazy { Tms(Media::class) }
    }
}
