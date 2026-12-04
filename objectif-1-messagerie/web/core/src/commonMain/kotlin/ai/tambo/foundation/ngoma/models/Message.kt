package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

/** Message foreign keys link it to its conversation and author. */
class Message : TModel<Message>() {
    var conversationId = IntField().default(0L)
    var authorId = IntField().default(0L)
    var text = TextField().default("")
    var time = IntField().default(0L)
    var replyToId = IntField().default(0L)
    var attachment = TextField().default("")
    var reactions = TextField().default("{}")
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)

    @TMignore var conversationId_ by conversationId
    @TMignore var authorId_ by authorId
    @TMignore var text_ by text
    @TMignore var time_ by time
    @TMignore var replyToId_ by replyToId
    @TMignore var attachment_ by attachment
    @TMignore var reactions_ by reactions
    @TMignore var edited_ by edited
    @TMignore var deleted_ by deleted

    companion object { val tms by lazy { Tms(Message::class) } }
}
