@file:OptIn(ExperimentalJsExport::class)
@file:Suppress("UNUSED_PARAMETER", "UNUSED_VARIABLE")

package ai.tambo.foundation.ngoma
import ai.tambo.foundation.ngoma.models.*
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.field.operation.*
import ai.tambo.tmodeler.generated.registerAllTModels
import ai.tambo.tmodeler.scheduler.*
import ai.tambo.tmodeler.tmodelerInit
import kotlinx.datetime.*
import kotlin.js.*

// Legacy account API kept for compatibility. The active API is declared in NGomaCore.kt.
object AccountCoreLegacy {
    const val DB_VERSION = 1

    private var ready = false
    private var currentIdent: String? = null

    fun initAccount(): Any {
        return TGate.data {
            Account.tms.commit()
        }}

    fun init(dbName: String): Boolean {
        if (ready) return true
        registerAllTModels()
        if (!tmodelerInit("$dbName-$DB_VERSION")) return false
        ready = true
        return true
    }

    fun signup(username: String, identifier: String, password: String, join: String = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).toString()): String {
        var res = "Compte créé avec succès"

        if (username.isEmpty() || identifier.isEmpty() || password.isEmpty()) {
            res = "Tous les champs sont obligatoires"
            return res
        }

        TGate.data {
            val existingUser = Account()
            val userExists = Account.tms.with(existingUser).lazy()
                .filter((existingUser.username eq username) or (existingUser.ident eq identifier))
                .build()

            if (userExists.isNotEmpty()) {
                res = "Compte existant"
            } else {
                val user = Account()
                user.username_ = username
                user.ident_ = identifier
                user.pass_ = password
                user.join_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                user.joinExport_ = user.join_.toString()
                user.joinExport_ = join
                Account.tms.save(user)
            }
        }
        return res
    }

    fun login(ident: String, pass: String): String {
        var result = "veuiller vous inscrire"
        TGate.data {
            val user = Account.tms.lambda
            val u = Account.tms.with(user).lazy().filter(user.ident eq ident).firstOrNull()
            if (u != null) {
                if (u.pass_ == pass) {
                    result = "connecté"
                } else {
                    result = "mot de passe incorrect"
                }
            }
        }
        return result
    }

    fun delete(): String {
        var res = "aucun compte connecté"

        TGate.data {
            val user = Account.tms.lambda
            val u = Account.tms.with(user).lazy()
                .filter(user.username eq currentIdent)
                .firstOrNull()

            if (u != null) {
                Account.tms.delete(u)
                res = "compte supprimé"
            }
        }
        return res
    }
    fun update(username: String, bio: String): String {
        var res = "aucun compte connecté"

        TGate.data {
            val user = Account.tms.lambda
            val u = Account.tms.with(user).lazy()
                .filter(user.username eq currentIdent)
                .firstOrNull()

            if (u != null) {
                Account.tms.update(u)
                res = "update"
            }
        }
        return res
    }

    fun users(): Unit{
        TGate.data {
            val user = Account.tms.all()
        }
        return user()
    }

    data class UserProfile(val username: String?, val bio: String?)

    fun user(): Unit{
        return TGate.data {
            val user = Account.tms.lambda
            val u = Account.tms.with(user).lazy().filter(user.username eq currentIdent).firstOrNull()
            u?.let {
                UserProfile(it.username_, it.bio_)
            } ?: UserProfile(null, null)
        }
    }
}

@JsExport
@JsName("accountInit")
fun AccountInit(dbName: String): Boolean = try {
    AccountCoreLegacy.init(dbName)
} catch (_: Throwable) {
    false
}

@JsExport
@JsName("signup")
fun signup(username: String, ident: String, pass: String, join: String): String =
    AccountCoreLegacy.signup(username, ident, pass, join)

@JsExport
@JsName("login")
fun login(ident: String, pass: String): String =
    AccountCoreLegacy.login(ident, pass)

@JsExport
@JsName("delete0")
fun delete(): String = AccountCoreLegacy.delete()

@JsExport
@JsName("update0")
fun update(username: String, bio: String): String =
    AccountCoreLegacy.update(username, bio)

@JsExport
@JsName("users")
fun users(): Unit = AccountCoreLegacy.users()

@JsExport
@JsName("user")
fun user(): Unit = AccountCoreLegacy.user()

