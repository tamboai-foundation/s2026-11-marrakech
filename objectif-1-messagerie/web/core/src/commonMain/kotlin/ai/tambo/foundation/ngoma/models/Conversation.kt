package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Traduction de types.ts : export type Conversation = { id, title, unread, pinned, muted, archived }
class Conversation : TModel<Conversation>() {

    var title = TextField().default("")
    var unread = IntField().default(0L)
    var pinned = BoolField().default(false)
    var muted = BoolField().default(false)
    var archived = BoolField().default(false)

    @TMignore var title_ by title
    @TMignore var unread_ by unread
    @TMignore var pinned_ by pinned
    @TMignore var muted_ by muted
    @TMignore var archived_ by archived

    companion object {
        val tms by lazy { Tms(Conversation::class) }
    }
}
