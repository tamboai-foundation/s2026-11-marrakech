# Services du core NGoma

Ce dossier contient les services métier qui lisent et modifient les modèles TModeler du core NGoma. Ils regroupent les règles de validation, les contrôles d’appartenance et les opérations sur les comptes, les conversations, les messages et les médias. La structure des données est décrite dans [`models/README.md`](../models/README.md).

## Vue d’ensemble

| Service | Responsabilité |
|---|---|
| [`UserService`](./UserService.kt) | Créer, authentifier, consulter, modifier et supprimer les comptes. |
| [`ConversationService`](./ConversationService.kt) | Créer et consulter les conversations, gérer les membres, les préférences et la suppression. |
| [`MessageService`](./MessageService.kt) | Lire et envoyer des messages, gérer les réponses, modifications, suppressions et réactions. |
| [`MediaService`](./MediaService.kt) | Stocker et lire le contenu des médias de message et de publication, puis nettoyer les médias orphelins. |
| [`PostService`](./PostService.kt) | Publier et gérer les publications, likes, commentaires et réponses. |

## Appels depuis le navigateur

Les services ne sont pas appelés directement depuis JavaScript. Les fonctions exportées de [`NGomaCore.kt`](../NGomaCore.kt) démarrent les opérations asynchrones; [`web/src/lib/tm.ts`](../../../../../../../../../src/lib/tm.ts) fournit les wrappers TypeScript qui attendent leurs résultats.

Les fonctions exportées suivent ces groupes :

- **Comptes** : `ngomaCreateUser`, `ngomaAuthenticateUser`, `ngomaCredentialParameters`, `ngomaUsers`, `ngomaUser`, `ngomaUpdateUser`, `ngomaDeleteUser`.
- **Conversations** : `ngomaCreateGroupConversation`, `ngomaCreateDirectConversation`, `ngomaAddConversationMember`, `ngomaConversations`, `ngomaConversation`, `ngomaUpdateConversationTitle`, `ngomaMarkConversationRead`, `ngomaSetConversationPreference`, `ngomaDeleteConversation`.
- **Messages et médias** : `ngomaConversationMessages`, `ngomaSendMessage`, `ngomaSendMessageWithAttachment`, `ngomaReadMedia`, `ngomaEditMessage`, `ngomaDeleteMessage`, `ngomaToggleMessageReaction`.
- **Publications** : `ngomaPosts`, `ngomaUserPosts`, `ngomaPublishPost`, `ngomaPublishPostWithMedia`, `ngomaEditPost`, `ngomaDeletePost`, `ngomaTogglePostLike`, `ngomaPostComments`, `ngomaAddPostComment`, `ngomaEditPostComment`, `ngomaDeletePostComment`, `ngomaTogglePostCommentLike`.

Les méthodes publiques des services sont `suspend` et utilisent `TGate.dataResult` pour exécuter les accès TModeler. Les résultats d’écriture sont généralement des booléens ou des identifiants (`0` indique un échec pour les créations); les listes et objets sont sérialisés en JSON. Selon l’opération, une erreur ou une absence de droit renvoie une valeur vide, `false`, `0`, `[]` ou une valeur par défaut plutôt qu’une exception destinée à l’interface.

## `UserService`

| Méthode | Comportement |
|---|---|
| `create(name, identifier, credential)` | Nettoie le nom, normalise l’identifiant en minuscules, refuse les valeurs vides, un identifiant déjà utilisé ou un justificatif invalide, puis crée le compte. |
| `credentialParameters(identifier)` | Renvoie le schéma, le nombre d’itérations et le sel du justificatif existant, sans renvoyer le justificatif complet. |
| `authenticate(identifier, credential)` | Compare l’identifiant normalisé et le justificatif; renvoie l’objet utilisateur (identifiant, nom et biographie) en JSON en cas de succès. |
| `users()` / `user(id)` | Renvoie la liste triée par nom ou un compte précis, sans inclure le champ de mot de passe. |
| `update(id, name, bio)` | Met à jour le nom et la biographie; le nom ne peut pas être vide. |
| `delete(id)` | Supprime le compte indiqué. Cette méthode ne supprime pas elle-même les conversations, messages ou médias qui le référencent. |

Le justificatif attendu suit la forme `pbkdf2-sha256$iterations$salt$derivedKey`. Le service vérifie le schéma, une plage d’itérations de 100 000 à 1 000 000, un sel hexadécimal de 32 caractères et une clé dérivée hexadécimale de 64 caractères. Le calcul PBKDF2 est effectué par le pont navigateur; le service conserve et compare la chaîne reçue.

## `ConversationService`

| Méthode | Comportement et contrôles |
|---|---|
| `createGroup(title, creatorId)` | Crée un groupe au titre non vide et inscrit son créateur comme membre. |
| `createDirect(userId, otherUserId)` | Crée une discussion directe entre deux comptes distincts; réutilise une discussion directe existante avec exactement ces deux membres si elle existe. |
| `addMember(conversationId, userId, actorId)` | Ajoute un utilisateur à un groupe si l’acteur est déjà membre et que l’utilisateur ne l’est pas encore. Les conversations directes ne sont pas modifiables par cette méthode. |
| `conversations(userId)` / `conversation(conversationId, userId)` | Renvoie les conversations de l’utilisateur ou une conversation précise, uniquement si l’utilisateur en est membre. Les listes sont triées par identifiant décroissant. |
| `updateTitle(conversationId, userId, title)` | Change le titre si le demandeur est le créateur et si le titre n’est pas vide. |
| `markRead(conversationId, userId)` | Met à jour `lastReadAt` pour le membre concerné. |
| `setPreference(conversationId, userId, preference, value)` | Modifie la préférence individuelle `pinned`, `muted` ou `archived` d’un membre. |
| `delete(conversationId, userId)` | Supprime la conversation si le demandeur en est le créateur, ainsi que ses messages, réactions, pièces jointes et membres; les médias ne sont supprimés que s’ils ne sont plus référencés. |

Le nombre de messages non lus est calculé depuis `lastReadAt`, ou depuis `joinedAt` s’il n’y a pas encore de date de lecture. Les messages de l’utilisateur lui-même et ceux supprimés logiquement ne sont pas comptés. Pour une discussion directe, le titre renvoyé est le nom de l’autre membre.

## `MessageService`

| Méthode | Comportement et contrôles |
|---|---|
| `messages(conversationId, userId)` | Renvoie les messages d’une conversation par date croissante si l’utilisateur en est membre; sinon renvoie une liste vide. |
| `send(conversationId, authorId, text, replyToId)` | Envoie un texte non vide si l’auteur est membre. Une réponse doit cibler un message non supprimé de la même conversation. Met à jour la date de modification de la conversation. |
| `sendWithAttachment(...)` | Enregistre le contenu du fichier, crée le message et son lien `MessageAttachment`; le texte peut être vide, mais le nom du fichier et le contenu doivent être valides. Une erreur pendant l’écriture déclenche le nettoyage des éléments créés. |
| `edit(messageId, authorId, text)` | Modifie le texte non vide d’un message non supprimé uniquement par son auteur et renseigne `editedAt`. |
| `delete(messageId, authorId)` | Effectue une suppression logique du message uniquement par son auteur; supprime ses liens de pièce jointe et les médias devenus orphelins. |
| `toggleReaction(messageId, userId, emoji)` | Ajoute ou retire la réaction de cet utilisateur. Le message doit être actif, l’utilisateur doit être membre et l’emoji ne peut pas être vide ni dépasser 16 caractères. |

Les messages sont sérialisés avec leurs identifiants, leur texte, leur date en millisecondes Unix, leur éventuel `replyToId`, leurs indicateurs `edited` et `deleted`, leurs pièces jointes et les totaux de réactions par emoji. Un message supprimé est conservé avec `deletedAt`, mais son texte et ses pièces jointes ne sont pas renvoyés.

## `MediaService`

- `create(...)` est une opération interne appelée par `MessageService.sendWithAttachment`. Elle crée le modèle `Media`, son `FileField` et les métadonnées du fichier; le type est déduit du MIME (`IMAGE`, `VIDEO` ou `DOCUMENT`).
- `read(mediaId, userId)` renvoie les métadonnées et les octets en JSON si le média est joint à un message actif d’une conversation dont l’utilisateur est membre, ou à une publication active visible dans le fil.
- `deleteIfUnreferenced(mediaId)` supprime le modèle et le fichier seulement lorsqu’aucun `MessageAttachment` ou `Post` ne référence encore ce média.
- Les noms de fichier sont nettoyés; les octets sont validés et limités à **256 KiB (262 144 octets) par fichier**. Le stockage actuel des octets utilise le `FileField` TModeler et une entrée `localStorage` du navigateur, sous une clé dérivée du chemin du média.

## `PostService`

| Méthode | Comportement et contrôles |
|---|---|
| `posts(viewerId)` / `userPosts(userId, viewerId)` | Renvoie les publications actives par ordre chronologique inverse; les identifiants de lecteur et d’auteur doivent désigner des comptes existants. |
| `publish(authorId, caption, filename, mimeType, bytesJson)` | Crée une publication avec une légende, un média ou les deux. Seuls les MIME `image/*` et `video/*` sont acceptés; le média suit la limite de stockage de 256 KiB. |
| `edit(postId, authorId, caption)` / `delete(postId, authorId)` | Réserve la modification et la suppression à l’auteur. La suppression est logique, retire les likes, masque le texte des commentaires et rend le média inaccessible. |
| `toggleLike(postId, userId)` | Bascule le like unique de l’utilisateur pour une publication active. |
| `comments(postId, viewerId)` / `addComment(postId, authorId, text, parentId)` | Liste et crée les commentaires d’une publication active. Une réponse doit cibler un commentaire racine de la même publication; le texte est limité à 2 000 caractères. |
| `editComment(commentId, authorId, text)` / `deleteComment(commentId, authorId)` | Autorise l’auteur du commentaire seulement; la suppression conserve un tombstone sans texte et retire ses likes. |
| `toggleCommentLike(commentId, userId)` | Bascule le like unique d’un utilisateur pour un commentaire actif. |

Les publications sérialisées incluent `mediaId` et `mediaType`; le core laisse `mediaUrl` vide. Le navigateur peut lire les octets avec `readMedia` et produire une URL locale. La suppression logique conserve la référence média dans le tombstone pour préserver l’intégrité du lien; ce fichier reste stocké localement, mais n’est plus lisible via `readMedia`.

## Sécurité et limites à garder en tête

- Ces opérations et données sont exécutées dans le core Wasm du navigateur et dans le stockage local; elles ne constituent pas une authentification ni une autorisation serveur. Les identifiants fournis par le client ne doivent pas être considérés comme une preuve d’identité dans un système multi-utilisateur réel.
- Le pont dérive le justificatif de compte avec PBKDF2 avant de l’envoyer au core, mais les comptes restent locaux au navigateur. Cela ne remplace pas un service serveur d’authentification et de gestion de secrets.
- `UserService.delete` n’effectue pas de suppression en cascade des données associées. Il faut définir une stratégie de suppression cohérente avant d’utiliser cette opération pour des comptes réels.
- La taille maximale d’un média est de **256 KiB (262 144 octets) par fichier**, pour les pièces jointes de messages comme pour les médias de publication. Les fichiers sont stockés localement dans le navigateur : ces services ne les téléversent ni ne les synchronisent avec un serveur. Pour accepter des fichiers plus volumineux ou les partager entre appareils, il faudra les envoyer à un backend.
- `ConversationService.addMember` permet à tout membre existant d’un groupe d’ajouter un autre membre; le modèle actuel ne définit pas de rôle d’administrateur.

## Du modèle à l’interface : le parcours complet

La chaîne complète est organisée en couches. Chaque couche traduit les données et le contrat de la couche précédente, afin que les composants React n’aient pas à connaître Kotlin, TModeler ou le stockage :

```text
Composant React
  → contrat TypeScript (types.ts)
  → bridge choisi par bridge.ts
  → adaptateur TModeler (tmodeler-*.ts)
  → wrappers et conversion JS/TypeScript (tm.ts)
  → fonction Kotlin/Wasm exportée (NGomaCore.kt)
  → service métier (services/*.kt)
  → modèle TModeler (models/*.kt) et stockage local
```

Le résultat suit le chemin inverse : le service renvoie une valeur, le core l’emballe, `tm.ts` la convertit, le bridge actualise son cache et notifie ses abonnés, puis l’interface relit les données et se réaffiche.

### 1. Modèles et démarrage du core

Les classes de [`models/`](../models/README.md) décrivent les champs et relations. KSP génère la fonction `registerAllTModels()` à partir de ces modèles. Dans [`NGomaCore.kt`](../NGomaCore.kt), `NGomaCore.init()` enregistre d’abord les modèles, puis appelle `tmodelerInit(...)` pour initialiser TModeler. Cet ordre permet aux services d’utiliser les gestionnaires comme `User.tms` ou `Message.tms` sans rencontrer un modèle non enregistré.

Au démarrage, [`App.tsx`](../../../../../../../../../src/App.tsx) attend `startTModeler()` avant d’appeler `accountBridge.restoreSession()`. [`tm.ts`](../../../../../../../../../src/lib/tm.ts) charge alors le module Kotlin/Wasm compilé et copié dans `src/core`, puis appelle `ngomaInit(DB_NAME)`. Dans la configuration actuelle, TModeler s’exécute dans le navigateur et utilise le stockage local : aucun backend distant n’est configuré par ces appels.

### 2. Contrats, implémentations et choix du bridge

[`types.ts`](../../../../../../../../../src/lib/types.ts) définit les contrats consommés par l’application : `AccountBridge`, `MessagingBridge` et `VideoBridge`. Ils expriment les opérations et les types attendus par l’interface sans imposer leur implémentation.

[`bridge.ts`](../../../../../../../../../src/lib/bridge.ts) choisit les implémentations utilisées : `TModelerAccountBridge`, `TModelerMessagingBridge` et `TModelerVideoBridge`. Ces adaptateurs, dans [`tmodeler-account.ts`](../../../../../../../../../src/lib/tmodeler-account.ts), [`tmodeler-messaging.ts`](../../../../../../../../../src/lib/tmodeler-messaging.ts) et [`tmodeler-video.ts`](../../../../../../../../../src/lib/tmodeler-video.ts), relient le contrat de l’application aux fonctions de `tm.ts`. Ils fournissent notamment les données depuis un cache synchrone, alors que les appels au core sont asynchrones. Après une opération, ils rechargent ou mettent à jour le cache et notifient leurs abonnés; certaines actions utilisent aussi une mise à jour optimiste pour que l’interface réagisse immédiatement.

### 3. Frontière TypeScript / Kotlin-Wasm

`tm.ts` déclare le type `NGomaCore`, charge le module Wasm, vérifie qu’il est initialisé avec `ready()` et expose des fonctions TypeScript pratiques, comme `users()`, `sendMessage()` ou `publishPost()`. Elles convertissent les valeurs échangées : identifiants JS en nombres acceptés par Wasm, JSON en objets TypeScript, et données de fichiers en tableaux d’octets lorsque nécessaire.

Les services Kotlin sont `suspend`. Les exports `@JsExport` de `NGomaCore.kt` démarrent donc une opération asynchrone et renvoient immédiatement un identifiant. `startOperation` lance le travail dans `TGate.scope`, puis stocke le résultat — ou une erreur — sous forme d’une enveloppe JSON. `tm.ts`, dans `runOperation`, interroge `ngomaOperationResult(id)` jusqu’à obtenir cette enveloppe (ou atteindre le délai maximal), puis résout ou rejette une `Promise`. Le composant React et le bridge n’ont ainsi pas à gérer directement le protocole de polling Wasm.

### 4. Le service exécute les règles métier

Une fonction exportée appelle le service correspondant, par exemple `ngomaSendMessage(...)` appelle `MessageService.send(...)`. Le service valide les paramètres et les autorisations, puis exécute les lectures et écritures TModeler dans `TGate.dataResult`. Il transforme ensuite le résultat en booléen, identifiant ou JSON adapté à l’export. Le modèle décrit la structure des données; c’est le service qui décide si une opération est permise et comment elle modifie les données.

### Exemple : envoyer un message

1. [`ConversationView.tsx`](../../../../../../../../../src/components/ConversationView.tsx) appelle `messagingBridge.send(...)` conformément au contrat `MessagingBridge`.
2. `TModelerMessagingBridge` récupère l’identifiant du compte courant et appelle `sendMessage(...)` dans `tm.ts`.
3. `tm.ts` appelle l’export Wasm `ngomaSendMessage(...)` et attend son résultat via `runOperation`.
4. `NGomaCore.kt` démarre `MessageService.send(...)`; le service vérifie l’appartenance à la conversation, crée le modèle `Message` et l’enregistre avec TModeler.
5. Le résultat revient dans `tm.ts`. Le bridge recharge ses messages/conversations, actualise son cache et émet une notification; le hook `useBridge` de [`Home.tsx`](../../../../../../../../../src/components/Home.tsx) déclenche alors le nouveau rendu.

Le même principe s’applique aux comptes et aux publications, avec leurs bridges, exports et services respectifs. Les composants consomment les contrats TypeScript; ils n’appellent ni les services Kotlin ni les modèles TModeler directement.