package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

/** The active account is stored in TModeler as well, so a reload restores the local session. */
class Session : TModel<Session>() {
    var userId = IntField().default(0L)
    @TMignore var userId_ by userId
    companion object { val tms by lazy { Tms(Session::class) } }
}
