package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Traduction de types.ts : export type Message = { id, conversationId, authorId, text, time,
// replyToId?, edited?, deleted?, attachment?, reactions }
// Les champs optionnels absents sont représentés par 0 / false / "" et omis dans le JSON.
class Message : TModel<Message>() {

    var conversationId = IntField().default(0L)
    var authorId = IntField().default(0L)
    var text = TextField().default("")
    var time = IntField().default(0L)
    var replyToId = IntField().default(0L)
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)
    var attachment = TextField().default("")
    /** Réactions : objet JSON `{"👍":2}` (kotlinx.serialization n'est pas requis pour le lire). */
    var reactions = TextField().default("{}")

    @TMignore var conversationId_ by conversationId
    @TMignore var authorId_ by authorId
    @TMignore var text_ by text
    @TMignore var time_ by time
    @TMignore var replyToId_ by replyToId
    @TMignore var edited_ by edited
    @TMignore var deleted_ by deleted
    @TMignore var attachment_ by attachment
    @TMignore var reactions_ by reactions

    companion object {
        val tms by lazy { Tms(Message::class) }
    }
}
