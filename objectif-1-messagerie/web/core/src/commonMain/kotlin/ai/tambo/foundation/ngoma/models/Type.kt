package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.media.AudioField
import ai.tambo.tmodeler.field.media.DocField
import ai.tambo.tmodeler.field.media.FileField
import ai.tambo.tmodeler.field.media.ImageField
import ai.tambo.tmodeler.field.media.VideoField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Modèle Type : un champ pour chaque type de média (doc TModeler, §8.3 Files and media).
// Les autres modèles référencent ce modèle au lieu de créer leurs propres champs fichiers.
class Type : TModel<Type>() {

    var file = FileField()
    var image = ImageField()
    var audio = AudioField()
    var video = VideoField()
    var document = DocField()

    @TMignore var file_ by file
    @TMignore var image_ by image
    @TMignore var audio_ by audio
    @TMignore var video_ by video
    @TMignore var document_ by document

    companion object {
        val tms by lazy { Tms(Type::class) }
    }
}
