@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.*
import ai.tambo.tmodeler.field.advanced.*
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms


class Account : TModel<Account>() {
    var username = TextField().notNull().default("")
    var ident = TextField().notNull().default("")
    var pass = TextField().notNull().default("")
    var bio = TextField().default("")
    var join = TimeField()
    var joinExport = TextField().default("")

    @TMignore var username_ by username
    @TMignore var ident_ by ident
    @TMignore var pass_ by pass
    @TMignore var bio_ by bio
    @TMignore var join_ by join
    @TMignore var joinExport_ by joinExport

    companion object {
        val tms by lazy { Tms(Account::class) }
    }
}
