@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.Account
import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.Message
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.PostComment
import ai.tambo.tmodeler.ms.ext.filter
import ai.tambo.tmodeler.ms.ext.lazy
import ai.tambo.tmodeler.tmodelerInit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * Point d'entrée Kotlin/Wasm : initialisation de TModeler et pont vers l'interface React.
 *
 * Contrat (voir docs/04-react.md §7) :
 *  - `@JsExport` uniquement sur des fonctions de premier niveau ;
 *  - entrées : `String`, `Boolean`, `Double` ;
 *  - sorties : `String` JSON (un graphe d'objets Kotlin ne passe pas la frontière JS ↔ Wasm) ;
 *  - les ids sont des `Double` (un `Long` 64 bits perd de la précision en JavaScript) ;
 *  - l'heure vient du côté TypeScript, exactement comme le faisaient les mocks.
 */
object NGomaCore {
    // Incrémenter pour repartir d'une base vide dans tous les navigateurs.
    // v2 : les ids n'étaient pas alignés (la table `_tstate` partage la séquence) et les
    // messages avaient un temps négatif — on repart d'une base propre.
    const val DB_VERSION = 2

    private var ready = false

    fun init(dbName: String, now: Double): Boolean {
        if (ready) return true
        registerAllTModels()
        if (!tmodelerInit("$dbName-$DB_VERSION")) return false
        Account.tms.commit()
        Conversation.tms.commit()
        Message.tms.commit()
        Post.tms.commit()
        PostComment.tms.commit()
        Note.tms.commit()
        seedIfEmpty(now)
        ready = true
        return true
    }

    // ---- Account ----

    fun accounts(query: String): String {
        val q = query.trim().lowercase()
        val items = allAccounts().filter {
            q.isEmpty() || it.name_.lowercase().contains(q) || it.bio_.lowercase().contains(q)
        }
        return items.joinToString(",", "[", "]") { dto(it) }
    }

    fun account(id: Double): String = findAccount(id)?.let { dto(it) } ?: ""

    fun createAccount(name: String, bio: String, now: Double): Double {
        val a = Account()
        a.name_ = name.trim()
        a.bio_ = bio
        a.joinedAt_ = now.toLong()
        a.isave()
        return a._id_.toDouble()
    }

    /**
     * Connexion : toujours le même compte « principal », comme le mock qui renvoie à chaque fois
     * l'utilisateur `ME`. `mainId` vient du stockage du navigateur ; à la toute première connexion
     * (0), on reprend le compte de démonstration laissé vide par le peuplement.
     */
    fun login(name: String, mainId: Double, now: Double): Double {
        val clean = name.trim().ifEmpty { "Moi" }
        val existing = if (mainId > 0) findAccount(mainId)
        else allAccounts().firstOrNull { it.name_.isEmpty() }
        val a = existing ?: Account()
        a.name_ = clean
        if (a.joinedAt_ == 0L) a.joinedAt_ = now.toLong()
        a.isave()
        return a._id_.toDouble()
    }

    fun updateAccount(id: Double, name: String, bio: String): Boolean {
        val a = findAccount(id) ?: return false
        val clean = name.trim()
        if (clean.isNotEmpty()) a.name_ = clean
        a.bio_ = bio
        a.isave()
        return true
    }

    fun deleteAccount(id: Double): Boolean {
        val a = findAccount(id) ?: return false
        a.idelete()
        return true
    }

    // ---- Conversation / Message ----

    fun conversations(): String =
        allConversations().joinToString(",", "[", "]") { dto(it) }

    fun createConversation(title: String): Double {
        val c = Conversation()
        c.title_ = title.trim().ifEmpty { "Nouvelle conversation" }
        c.isave()
        return c._id_.toDouble()
    }

    /** Modifie un booléen (`pinned`, `muted`, `archived`) ou le compteur `unread` d'une conversation. */
    fun patchConversation(id: Double, key: String, value: Double): Boolean {
        val c = findConversation(id) ?: return false
        when (key) {
            "unread" -> c.unread_ = value.toLong()
            "pinned" -> c.pinned_ = value != 0.0
            "muted" -> c.muted_ = value != 0.0
            "archived" -> c.archived_ = value != 0.0
            else -> return false
        }
        c.isave()
        return true
    }

    fun messages(conversationId: Double): String =
        allMessages().filter { it.conversationId_ == conversationId.toLong() }
            .joinToString(",", "[", "]") { dto(it) }

    fun sendMessage(
        conversationId: Double,
        authorId: Double,
        text: String,
        replyToId: Double,
        attachment: String,
        time: Double,
    ): Double {
        val m = Message()
        m.conversationId_ = conversationId.toLong()
        m.authorId_ = authorId.toLong()
        m.text_ = text
        m.time_ = time.toLong()
        m.replyToId_ = replyToId.toLong()
        m.attachment_ = attachment
        m.isave()
        return m._id_.toDouble()
    }

    fun editMessage(id: Double, text: String): Boolean {
        val m = findMessage(id) ?: return false
        m.text_ = text
        m.edited_ = true
        m.isave()
        return true
    }

    fun removeMessage(id: Double): Boolean {
        val m = findMessage(id) ?: return false
        m.deleted_ = true
        m.text_ = ""
        m.attachment_ = ""
        m.isave()
        return true
    }

    fun reactMessage(id: Double, emoji: String): Boolean {
        val m = findMessage(id) ?: return false
        val counts = parseObj(m.reactions_)
        counts[emoji] = (counts[emoji] ?: 0L) + 1L
        m.reactions_ = toJsonObj(counts)
        m.isave()
        return true
    }

    // ---- Publication / Commentaire ----

    fun posts(): String = allPosts().joinToString(",", "[", "]") { dto(it) }

    fun createPost(authorId: Double, caption: String, mediaUrl: String, mediaType: String, time: Double): String {
        val p = Post()
        p.authorId_ = authorId.toLong()
        p.caption_ = caption.trim()
        p.mediaUrl_ = mediaUrl
        p.mediaType_ = mediaType
        p.time_ = time.toLong()
        p.isave()
        return dto(p)
    }

    fun editPost(id: Double, caption: String): Boolean {
        val p = findPost(id) ?: return false
        p.caption_ = caption.trim()
        p.edited_ = true
        p.isave()
        return true
    }

    fun removePost(id: Double): Boolean {
        val p = findPost(id) ?: return false
        val postId = p._id_
        p.idelete()
        allComments().filter { it.postId_ == postId }.forEach { it.idelete() }
        return true
    }

    fun toggleLikePost(id: Double, userId: Double): Boolean {
        val p = findPost(id) ?: return false
        val likes = parseArray(p.likes_)
        val uid = userId.toLong()
        p.likes_ = toJsonArray(if (likes.contains(uid)) likes - uid else likes + uid)
        p.isave()
        return true
    }

    fun comments(): String = allComments().joinToString(",", "[", "]") { dto(it) }

    fun createComment(postId: Double, authorId: Double, text: String, parentId: Double, time: Double): Double {
        val c = PostComment()
        c.postId_ = postId.toLong()
        c.authorId_ = authorId.toLong()
        c.text_ = text.trim()
        c.time_ = time.toLong()
        c.parentId_ = parentId.toLong()
        c.isave()
        return c._id_.toDouble()
    }

    fun editComment(id: Double, text: String): Boolean {
        val c = findComment(id) ?: return false
        c.text_ = text.trim()
        c.edited_ = true
        c.isave()
        return true
    }

    fun removeComment(id: Double): Boolean {
        val c = findComment(id) ?: return false
        c.deleted_ = true
        c.text_ = ""
        c.isave()
        return true
    }

    fun toggleLikeComment(id: Double, userId: Double): Boolean {
        val c = findComment(id) ?: return false
        val likes = parseArray(c.likes_)
        val uid = userId.toLong()
        c.likes_ = toJsonArray(if (likes.contains(uid)) likes - uid else likes + uid)
        c.isave()
        return true
    }

    // ---- Modèle Note (exemple existant) ----

    fun createNote(title: String, content: String): Double {
        val note = Note()
        note.title_ = title
        note.content_ = content
        note.isave()
        return 1.0
    }

    fun noteCount(): Double = allNotes().size.toDouble()

    // ---- Lecture / recherche (le web ne sait pas faire de JOIN : on filtre en Kotlin) ----

    private fun allAccounts() = Account.tms.with(Account()).lazy().filter().coreBuild()

    private fun allConversations() = Conversation.tms.with(Conversation()).lazy().filter().coreBuild()

    private fun allMessages() = Message.tms.with(Message()).lazy().filter().coreBuild()

    private fun allPosts() = Post.tms.with(Post()).lazy().filter().coreBuild()

    private fun allComments() = PostComment.tms.with(PostComment()).lazy().filter().coreBuild()

    private fun allNotes() = Note.tms.with(Note()).lazy().filter().coreBuild()

    private fun findAccount(id: Double) = allAccounts().find { it._id_ == id.toLong() }

    private fun findConversation(id: Double) = allConversations().find { it._id_ == id.toLong() }

    private fun findMessage(id: Double) = allMessages().find { it._id_ == id.toLong() }

    private fun findPost(id: Double) = allPosts().find { it._id_ == id.toLong() }

    private fun findComment(id: Double) = allComments().find { it._id_ == id.toLong() }

    /**
     * Premier lancement : on recrée le jeu de démonstration des mocks, mais stocké par TModeler.
     * TModeler partage sa séquence d'identifiants avec sa table d'état `_tstate` : les ids ne sont
     * donc pas prévisibles (2, 4, 6…). On les capture à la création et on s'en sert pour tout
     * relier — jamais d'id codé en dur. `now` vient du côté JavaScript : Kotlin/Wasm n'a pas
     * d'horloge commune utilisable ici.
     */
    private fun seedIfEmpty(now: Double) {
        if (allAccounts().isNotEmpty()) return
        val base = now.toLong()
        val day = 86_400_000L

        fun account(name: String, bio: String, joinedAt: Long): Long {
            val a = Account()
            a.name_ = name
            a.bio_ = bio
            a.joinedAt_ = joinedAt
            a.isave()
            return a._id_
        }

        // Premier compte : laissé vide, c'est l'utilisateur courant, rempli à la connexion.
        val meId = account("", "", 0L)
        val awaId = account("Awa Traoré", "Développeuse mobile, Bamako.", base - 30 * day)
        val kofiId = account("Kofi Mensah", "Design et vidéo, Accra.", base - 20 * day)
        val fatouId = account("Fatou Diop", "Étudiante en informatique, Dakar.", base - 12 * day)
        val moussaId = account("Moussa Keita", "Cybersécurité.", base - 5 * day)
        val aichaId = account("Aïcha Bello", "Passionnée de musique et de code.", base - 2 * day)

        fun conversation(title: String, unread: Long, pinned: Boolean, muted: Boolean): Long {
            val c = Conversation()
            c.title_ = title
            c.unread_ = unread
            c.pinned_ = pinned
            c.muted_ = muted
            c.isave()
            return c._id_
        }

        val awaConv = conversation("Awa Traoré", 2, pinned = true, muted = false)
        val teamConv = conversation("Équipe NGoma", 0, pinned = false, muted = false)
        val kofiConv = conversation("Kofi Mensah", 1, pinned = false, muted = false)
        val fatouConv = conversation("Fatou Diop", 0, pinned = false, muted = true)

        fun message(conversationId: Long, authorId: Long, text: String, agoMs: Long) {
            val m = Message()
            m.conversationId_ = conversationId
            m.authorId_ = authorId
            m.text_ = text
            m.time_ = base - agoMs
            m.isave()
        }

        message(awaConv, awaId, "Salut ! Tu as vu le nouveau projet ?", 3_600_000L)
        message(awaConv, awaId, "On commence demain matin.", 3_500_000L)
        message(teamConv, kofiId, "Bienvenue dans l'équipe NGoma.", 86_400_000L)
        message(teamConv, meId, "Merci, content d'être là !", 86_300_000L)
        message(kofiConv, fatouId, "Tu peux m'envoyer le rapport ?", 7_200_000L)
        message(fatouConv, moussaId, "Bonne journée à tous.", 172_800_000L)

        fun post(authorId: Long, caption: String, agoMs: Long, likes: List<Long>): Long {
            val p = Post()
            p.authorId_ = authorId
            p.caption_ = caption
            p.time_ = base - agoMs
            p.likes_ = toJsonArray(likes)
            p.isave()
            return p._id_
        }

        val firstPost = post(awaId, "Ma première application de messagerie, étape par étape ✨", 3_600_000L, listOf(kofiId, fatouId, aichaId))
        post(kofiId, "Un petit tour dans les coulisses de notre équipe 🎬", 86_400_000L, listOf(awaId))
        post(fatouId, "Astuce du jour : tester chaque écran avant de le montrer.", 20_000_000L, listOf(awaId, kofiId, aichaId))
        post(moussaId, "Pourquoi on chiffre les messages ? Explication en 30 secondes.", 90_000_000L, emptyList())
        post(aichaId, "Bienvenue sur NGoma 👋", 180_000_000L, listOf(awaId, kofiId))

        fun comment(authorId: Long, text: String, agoMs: Long, parentId: Long): Long {
            val c = PostComment()
            c.postId_ = firstPost
            c.authorId_ = authorId
            c.text_ = text
            c.time_ = base - agoMs
            c.parentId_ = parentId
            c.isave()
            return c._id_
        }

        val reply = comment(kofiId, "Bravo, très clair !", 3_000_000L, 0)
        comment(fatouId, "Merci pour le partage 🙏", 2_800_000L, 0)
        comment(awaId, "Merci Kofi !", 2_500_000L, reply)
    }
}

// ---- Sérialisation JSON minimale (le plugin kotlinx.serialization n'est pas actif) ----

private const val HEX = "0123456789abcdef"

/** Échappe les caractères spéciaux d'une chaîne pour l'inclure dans du JSON (sans les guillemets). */
private fun esc(s: String): String = buildString {
    for (c in s) {
        when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c.code < 32) {
                append("\\u00")
                append(HEX[c.code shr 4])
                append(HEX[c.code and 15])
            } else append(c)
        }
    }
}

/** Construction d'un objet JSON : seules les valeurs présentes sont écrites (champs optionnels). */
private class Obj {
    private val parts = mutableListOf<String>()

    fun str(key: String, value: String) { parts += "\"$key\":\"${esc(value)}\"" }
    fun num(key: String, value: Long) { parts += "\"$key\":$value" }
    fun bool(key: String, value: Boolean) { parts += "\"$key\":$value" }
    fun raw(key: String, value: String) { parts += "\"$key\":$value" }
    fun optNum(key: String, value: Long) { if (value != 0L) num(key, value) }
    fun optStr(key: String, value: String) { if (value.isNotEmpty()) str(key, value) }
    fun optBool(key: String, value: Boolean) { if (value) bool(key, value) }

    override fun toString() = parts.joinToString(",", "{", "}")
}

// ---- Formes JSON attendues par src/lib/types.ts ----

private fun dto(a: Account) = Obj().apply {
    num("id", a._id_)
    str("name", a.name_)
    str("bio", a.bio_)
    num("joinedAt", a.joinedAt_)
}.toString()

private fun dto(c: Conversation) = Obj().apply {
    num("id", c._id_)
    str("title", c.title_)
    num("unread", c.unread_)
    bool("pinned", c.pinned_)
    bool("muted", c.muted_)
    bool("archived", c.archived_)
}.toString()

private fun dto(m: Message) = Obj().apply {
    num("id", m._id_)
    num("conversationId", m.conversationId_)
    num("authorId", m.authorId_)
    str("text", m.text_)
    num("time", m.time_)
    optNum("replyToId", m.replyToId_)
    optBool("edited", m.edited_)
    optBool("deleted", m.deleted_)
    optStr("attachment", m.attachment_)
    raw("reactions", if (m.reactions_.isBlank()) "{}" else m.reactions_)
}.toString()

private fun dto(p: Post) = Obj().apply {
    num("id", p._id_)
    num("authorId", p.authorId_)
    str("caption", p.caption_)
    str("mediaUrl", p.mediaUrl_)
    optStr("mediaType", p.mediaType_)
    num("time", p.time_)
    optBool("edited", p.edited_)
    raw("likes", if (p.likes_.isBlank()) "[]" else p.likes_)
}.toString()

private fun dto(c: PostComment) = Obj().apply {
    num("id", c._id_)
    num("postId", c.postId_)
    num("authorId", c.authorId_)
    str("text", c.text_)
    num("time", c.time_)
    optNum("parentId", c.parentId_)
    optBool("edited", c.edited_)
    optBool("deleted", c.deleted_)
    raw("likes", if (c.likes_.isBlank()) "[]" else c.likes_)
}.toString()

// ---- Listes et objets JSON (kotlinx.serialization fournit le parseur, le plugin n'est pas requis) ----

private fun parseArray(raw: String): List<Long> =
    if (raw.isBlank()) emptyList()
    else Json.parseToJsonElement(raw).jsonArray.map { it.jsonPrimitive.content.toLong() }

private fun toJsonArray(ids: List<Long>): String = ids.joinToString(",", "[", "]")

private fun parseObj(raw: String): MutableMap<String, Long> =
    if (raw.isBlank()) mutableMapOf()
    else Json.parseToJsonElement(raw).jsonObject
        .mapValues { it.value.jsonPrimitive.content.toLong() }
        .toMutableMap()

private fun toJsonObj(values: Map<String, Long>): String =
    values.entries.joinToString(",", "{", "}") { "\"${esc(it.key)}\":${it.value}" }

// ---- Exports visibles depuis JavaScript (fonctions de premier niveau uniquement) ----

@JsExport @JsName("ngomaInit")
fun ngomaInit(dbName: String, now: Double): Boolean = try {
    NGomaCore.init(dbName, now)
} catch (_: Throwable) {
    false
}

@JsExport @JsName("ngomaAccountList")
fun ngomaAccountList(query: String): String = NGomaCore.accounts(query)

@JsExport @JsName("ngomaAccountUser")
fun ngomaAccountUser(id: Double): String = NGomaCore.account(id)

@JsExport @JsName("ngomaAccountCreate")
fun ngomaAccountCreate(name: String, bio: String, now: Double): Double =
    NGomaCore.createAccount(name, bio, now)

@JsExport @JsName("ngomaAccountLogin")
fun ngomaAccountLogin(name: String, mainId: Double, now: Double): Double =
    NGomaCore.login(name, mainId, now)

@JsExport @JsName("ngomaAccountUpdate")
fun ngomaAccountUpdate(id: Double, name: String, bio: String): Boolean =
    NGomaCore.updateAccount(id, name, bio)

@JsExport @JsName("ngomaAccountDelete")
fun ngomaAccountDelete(id: Double): Boolean = NGomaCore.deleteAccount(id)

@JsExport @JsName("ngomaConvList")
fun ngomaConvList(): String = NGomaCore.conversations()

@JsExport @JsName("ngomaConvCreate")
fun ngomaConvCreate(title: String): Double = NGomaCore.createConversation(title)

@JsExport @JsName("ngomaConvPatch")
fun ngomaConvPatch(id: Double, key: String, value: Double): Boolean =
    NGomaCore.patchConversation(id, key, value)

@JsExport @JsName("ngomaMsgList")
fun ngomaMsgList(conversationId: Double): String = NGomaCore.messages(conversationId)

@JsExport @JsName("ngomaMsgSend")
fun ngomaMsgSend(
    conversationId: Double,
    authorId: Double,
    text: String,
    replyToId: Double,
    attachment: String,
    time: Double,
): Double = NGomaCore.sendMessage(conversationId, authorId, text, replyToId, attachment, time)

@JsExport @JsName("ngomaMsgEdit")
fun ngomaMsgEdit(id: Double, text: String): Boolean = NGomaCore.editMessage(id, text)

@JsExport @JsName("ngomaMsgRemove")
fun ngomaMsgRemove(id: Double): Boolean = NGomaCore.removeMessage(id)

@JsExport @JsName("ngomaMsgReact")
fun ngomaMsgReact(id: Double, emoji: String): Boolean = NGomaCore.reactMessage(id, emoji)

@JsExport @JsName("ngomaPostList")
fun ngomaPostList(): String = NGomaCore.posts()

@JsExport @JsName("ngomaPostCreate")
fun ngomaPostCreate(authorId: Double, caption: String, mediaUrl: String, mediaType: String, time: Double): String =
    NGomaCore.createPost(authorId, caption, mediaUrl, mediaType, time)

@JsExport @JsName("ngomaPostEdit")
fun ngomaPostEdit(id: Double, caption: String): Boolean = NGomaCore.editPost(id, caption)

@JsExport @JsName("ngomaPostRemove")
fun ngomaPostRemove(id: Double): Boolean = NGomaCore.removePost(id)

@JsExport @JsName("ngomaPostLike")
fun ngomaPostLike(id: Double, userId: Double): Boolean = NGomaCore.toggleLikePost(id, userId)

@JsExport @JsName("ngomaCommentList")
fun ngomaCommentList(): String = NGomaCore.comments()

@JsExport @JsName("ngomaCommentCreate")
fun ngomaCommentCreate(postId: Double, authorId: Double, text: String, parentId: Double, time: Double): Double =
    NGomaCore.createComment(postId, authorId, text, parentId, time)

@JsExport @JsName("ngomaCommentEdit")
fun ngomaCommentEdit(id: Double, text: String): Boolean = NGomaCore.editComment(id, text)

@JsExport @JsName("ngomaCommentRemove")
fun ngomaCommentRemove(id: Double): Boolean = NGomaCore.removeComment(id)

@JsExport @JsName("ngomaCommentLike")
fun ngomaCommentLike(id: Double, userId: Double): Boolean = NGomaCore.toggleLikeComment(id, userId)

@JsExport @JsName("ngomaCreateNote")
fun ngomaCreateNote(title: String, content: String): Double = NGomaCore.createNote(title, content)

@JsExport @JsName("ngomaNoteCount")
fun ngomaNoteCount(): Double = NGomaCore.noteCount()
