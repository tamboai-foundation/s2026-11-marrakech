@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms


class MessageAttachment : TModel<MessageAttachment>() {

    var message = ModelField(Message::class)
    var media = ModelField(Media::class)
    var position = IntField().default(0)

    @TMignore
    var message_ by message

    @TMignore
    var media_ by media
    
    @TMignore
    var position_ by position

    companion object {
        val tms by lazy { Tms(MessageAttachment::class) }
    }
}
