package ai.tambo.foundation.ngoma.services

import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

object UserService {
    private const val CREDENTIAL_SCHEME = "pbkdf2-sha256"

    suspend fun create(name: String, identifier: String, credential: String): Boolean {
        val cleanName = name.trim()
        val cleanIdentifier = normalizeIdentifier(identifier)
        if (cleanName.isEmpty() || cleanIdentifier.isEmpty() || !isValidCredential(credential)) return false

        return TGate.dataResult(default = false) {
            val existing = User.tms.all().firstOrNull { it.identifier_ == cleanIdentifier }
            if (existing != null) return@dataResult false

            val user = User()
            user.name_ = cleanName
            user.identifier_ = cleanIdentifier
            user.password_ = credential
            user.joinedAt_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
            User.tms.save(user)
            true
        }
    }

    suspend fun authenticate(identifier: String, credential: String): String =
        TGate.dataResult(default = "") {
            val normalizedIdentifier = normalizeIdentifier(identifier)
            val user = User.tms.all().firstOrNull { it.identifier_ == normalizedIdentifier }
            if (user != null && isValidCredential(credential) && user.password_ == credential) encodeUser(user) else ""
        }

    suspend fun credentialParameters(identifier: String): String =
        TGate.dataResult(default = "") {
            val normalizedIdentifier = normalizeIdentifier(identifier)
            val parts = User.tms.all()
                .firstOrNull { it.identifier_ == normalizedIdentifier }
                ?.password_
                ?.split('$')
            if (parts != null && parts.size == 4 && isValidCredential(parts.joinToString("$"))) {
                parts.take(3).joinToString("$")
            } else {
                ""
            }
        }

    suspend fun users(): String =
        TGate.dataResult(default = "[]") {
            Json.encodeToString(
                JsonArray.serializer(),
                buildJsonArray {
                    User.tms.all().sortedBy { it.name_.lowercase() }.forEach { add(userJson(it)) }
                },
            )
        }

    suspend fun user(id: Long): String =
        TGate.dataResult(default = "") {
            User.tms.get(id)?.let(::encodeUser) ?: ""
        }

    suspend fun update(id: Long, name: String, bio: String): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return false

        return TGate.dataResult(default = false) {
            val user = User.tms.get(id) ?: return@dataResult false
            user.name_ = cleanName
            user.bio_ = bio.trim()
            user.update()
            true
        }
    }

    suspend fun delete(id: Long): Boolean =
        TGate.dataResult(default = false) {
            val user = User.tms.get(id) ?: return@dataResult false
            User.tms.delete(user)
            true
        }

    private fun normalizeIdentifier(identifier: String): String = identifier.trim().lowercase()

    private fun isValidCredential(value: String): Boolean {
        val parts = value.split('$')
        if (parts.size != 4 || parts[0] != CREDENTIAL_SCHEME) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        return iterations in 100_000..1_000_000 &&
            parts[2].length == 32 &&
            parts[2].all(::isHexDigit) &&
            parts[3].length == 64 &&
            parts[3].all(::isHexDigit)
    }

    private fun isHexDigit(char: Char): Boolean = char in '0'..'9' || char.lowercaseChar() in 'a'..'f'

    private fun encodeUser(user: User): String = Json.encodeToString(JsonObject.serializer(), userJson(user))

    private fun userJson(user: User): JsonObject = buildJsonObject {
        put("id", JsonPrimitive(user._id_))
        put("name", JsonPrimitive(user.name_))
        put("bio", JsonPrimitive(user.bio_))
    }
}