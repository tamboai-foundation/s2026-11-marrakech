@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.foundation.ngoma.services.UserService
import ai.tambo.tmodeler.ms.ext.filter
import ai.tambo.tmodeler.ms.ext.lazy
import ai.tambo.tmodeler.tmodelerInit
import ai.tambo.tmodeler.scheduler.TGate
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.save
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

import ai.tambo.tmodeler.scheduler.TmsScope

private var nextOperationId = 0
private val operationResults = mutableMapOf<Int, String?>()

private fun startOperation(operation: suspend () -> JsonElement): Double {
    val id = ++nextOperationId
    operationResults[id] = null
    TGate.scope.launch {
        operationResults[id] = try {
            Json.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("ok", JsonPrimitive(true))
                    put("value", operation())
                },
            )
        } catch (error: Throwable) {
            Json.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("ok", JsonPrimitive(false))
                    put("error", JsonPrimitive(error.message ?: "TModeler operation failed"))
                },
            )
        }
    }
    return id.toDouble()
}

/**
 * Point d'entrée Kotlin/Wasm : seulement l'initialisation de TModeler et un exemple de modèle (Note).
 * Les ids transitent en nombres JS ; le contenu est renvoyé en JSON (String).
 */
object NGomaCore {
    // Incrémenter pour repartir d'une base vide dans tous les navigateurs.
    const val DB_VERSION = 1

    private var ready = false

    fun init(dbName: String): Boolean {
        if (ready) return true
        registerAllTModels()
        if (!tmodelerInit("$dbName-$DB_VERSION")) return false
        ready = true
        return true
    }

    fun createNote(title: String, content: String): Double {
        val note = Note()
        note.title_ = title
        note.content_ = content
        note.isave()
        return 1.0
    }

    fun noteCount(): Double = Note.tms.with(Note()).lazy().filter().coreBuild().size.toDouble()
}

@JsExport
@JsName("ngomaInit")
fun ngomaInit(dbName: String): Boolean = try {
    NGomaCore.init(dbName)
} catch (_: Throwable) {
    false
}

@JsExport
@JsName("ngomaCreateNote")
fun ngomaCreateNote(title: String, content: String): Double = NGomaCore.createNote(title, content)

@JsExport
@JsName("ngomaNoteCount")
fun ngomaNoteCount(): Double = NGomaCore.noteCount()

@JsExport
@JsName("ngomaCreateUser")
fun ngomaCreateUser(name: String, identifier: String, credential: String): Double =
    startOperation { JsonPrimitive(UserService.create(name, identifier, credential)) }

@JsExport
@JsName("ngomaAuthenticateUser")
fun ngomaAuthenticateUser(identifier: String, credential: String): Double =
    startOperation { JsonPrimitive(UserService.authenticate(identifier, credential)) }

@JsExport
@JsName("ngomaCredentialParameters")
fun ngomaCredentialParameters(identifier: String): Double =
    startOperation { JsonPrimitive(UserService.credentialParameters(identifier)) }

@JsExport
@JsName("ngomaUsers")
fun ngomaUsers(): Double = startOperation { JsonPrimitive(UserService.users()) }

@JsExport
@JsName("ngomaUser")
fun ngomaUser(id: Double): Double = startOperation { JsonPrimitive(UserService.user(id.toLong())) }

@JsExport
@JsName("ngomaUpdateUser")
fun ngomaUpdateUser(id: Double, name: String, bio: String): Double =
    startOperation { JsonPrimitive(UserService.update(id.toLong(), name, bio)) }

@JsExport
@JsName("ngomaDeleteUser")
fun ngomaDeleteUser(id: Double): Double = startOperation { JsonPrimitive(UserService.delete(id.toLong())) }

@JsExport
@JsName("ngomaOperationResult")
fun ngomaOperationResult(id: Double): String {
    val operationId = id.toInt()
    if (!operationResults.containsKey(operationId)) return ""
    val result = operationResults[operationId] ?: return ""
    operationResults.remove(operationId)
    return result
}
