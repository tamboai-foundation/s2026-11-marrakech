@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class Message : TModel<Message>() {

    var conversation = ModelField(Conversation::class)
    var author = ModelField(User::class)
    var text = TextField().default("")

    var createdAt = TimeField()
    var editedAt = TimeField().nullable()
    var deletedAt = TimeField().nullable()

    var replyTo = ModelField(Message::class).nullable()

    @TMignore
    var conversation_ by conversation

    @TMignore
    var author_ by author

    @TMignore
    var text_ by text

    @TMignore
    var createdAt_ by createdAt

    @TMignore
    var editedAt_ by editedAt

    @TMignore
    var deletedAt_ by deletedAt

    @TMignore
    var replyTo_ by replyTo

    companion object {
        val tms by lazy { Tms(Message::class) }
    }
}
