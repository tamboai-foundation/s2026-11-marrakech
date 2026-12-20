@file:Suppress("RUNTIME_ANNOTATION_NOT_SUPPORTED")

package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms
import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.advanced.ModelField

enum class ConversationType {
    DIRECT, GROUPE
}

class Conversation : TModel<Conversation>() {
    var kind = EnumField(ConversationType.values()).default(ConversationType.DIRECT).notNull()
    var title = TextField().default("")
    var createdBy = ModelField(User::class)
    var createdAt = TimeField()
    var updatedAt = TimeField().nullable()

    @TMignore
    var kind_ by kind

    @TMignore
    var title_ by title

    @TMignore
    var createdBy_ by createdBy

    @TMignore
    var createdAt_ by createdAt

    @TMignore
    var updatedAt_ by updatedAt

    companion object {
        val tms by lazy { Tms(Conversation::class) }
    }
}
