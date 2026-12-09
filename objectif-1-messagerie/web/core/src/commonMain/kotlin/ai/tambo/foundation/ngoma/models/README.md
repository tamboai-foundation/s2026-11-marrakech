# Modèles de données NGoma

Ce dossier contient les modèles TModeler du core NGoma. Ils décrivent les données persistées et les références entre elles; les opérations de création, de lecture, de modification et de suppression doivent être portées par les services du core.

Les modèles métier présentés ici couvrent les comptes, les conversations, les messages, leurs médias et les publications vidéo. `Note` est un modèle d’exemple indépendant de la messagerie.

## Vue d’ensemble

| Modèle | Rôle |
|---|---|
| [`User`](./User.kt) | Représente un compte et les informations de profil de son propriétaire. |
| [`Conversation`](./Conversation.kt) | Représente une discussion directe ou de groupe. |
| [`ConversationMember`](./ConversationMember.kt) | Associe un utilisateur à une conversation et conserve ses réglages individuels. |
| [`Message`](./Message.kt) | Représente un message publié dans une conversation, y compris une réponse éventuelle. |
| [`MessageReaction`](./MessageReaction.kt) | Enregistre la réaction d’un utilisateur à un message. |
| [`Media`](./Media.kt) | Décrit un fichier média appartenant à un utilisateur. |
| [`MessageAttachment`](./MessageAttachment.kt) | Associe un média à un message et définit sa position dans ce message. |
| [`Post`](./Post.kt) | Représente une publication avec une légende et un média facultatif. |
| [`PostLike`](./PostLike.kt) | Enregistre le like d’un utilisateur sur une publication. |
| [`PostComment`](./PostComment.kt) | Représente un commentaire ou une réponse à une publication. |
| [`PostCommentLike`](./PostCommentLike.kt) | Enregistre le like d’un utilisateur sur un commentaire. |
| [`Note`](./Note.kt) | Modèle de démonstration TModeler avec un titre et un contenu; il n’est pas relié aux entités de messagerie. |

## Modèles métier

### `User`

Un `User` représente un compte ainsi que les informations d’identification et d’affichage de la personne.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `name` | `TextField` | Nom affiché; le modèle lui donne une valeur vide par défaut et le marque `notNull`. |
| `bio` | `TextField` | Biographie, vide par défaut. |
| `identifier` | `TextField` | Identifiant de connexion; déclaré `unique()`. |
| `password` | `TextField` | Champ de mot de passe présent dans le modèle actuel. Voir la note de sécurité ci-dessous. |
| `joinedAt` | `TimeField` | Date et heure d’inscription, à renseigner lors de la création. |

Les autres modèles référencent `User` pour identifier un créateur, un membre, un auteur, un propriétaire de média ou une personne ayant réagi à un message.

### `Conversation`

Une `Conversation` est le conteneur d’une discussion. `kind` utilise l’énumération `ConversationType`, actuellement composée de `DIRECT` et `GROUPE`.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `kind` | `EnumField<ConversationType>` | Type de discussion; vaut `DIRECT` par défaut et est déclaré non nul. |
| `title` | `TextField` | Titre de la conversation, vide par défaut; particulièrement utile pour un groupe. |
| `createdBy` | `ModelField<User>` | Utilisateur à l’origine de la création. |
| `createdAt` | `TimeField` | Date et heure de création, à renseigner dans le service. |
| `updatedAt` | `TimeField` nullable | Date de la dernière mise à jour, facultative. |

Les membres sont stockés dans `ConversationMember` et les messages dans `Message`, plutôt que dans des listes intégrées à la conversation.

### `ConversationMember`

`ConversationMember` est le modèle de liaison entre `Conversation` et `User`. Il permet de conserver les paramètres propres à chaque utilisateur dans chaque conversation.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `conversation` | `ModelField<Conversation>` | Conversation à laquelle l’utilisateur participe. |
| `user` | `ModelField<User>` | Utilisateur participant. |
| `joinedAt` | `TimeField` | Date d’adhésion, à renseigner à la création de la liaison. |
| `lastReadAt` | `TimeField` nullable | Dernier moment de lecture connu; peut servir à calculer les messages non lus. |
| `pinned` | `BoolField` | Conversation épinglée pour cet utilisateur; `false` par défaut. |
| `muted` | `BoolField` | Notifications mises en sourdine pour cet utilisateur; `false` par défaut. |
| `archived` | `BoolField` | Conversation archivée pour cet utilisateur; `false` par défaut. |

Les préférences sont placées sur cette liaison, car deux membres d’une même conversation peuvent avoir des réglages différents.

### `Message`

Un `Message` appartient à une conversation et possède un auteur. Il peut aussi faire référence à un autre message pour représenter une réponse.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `conversation` | `ModelField<Conversation>` | Conversation contenant le message. |
| `author` | `ModelField<User>` | Auteur du message. |
| `text` | `TextField` | Texte du message, vide par défaut. |
| `createdAt` | `TimeField` | Date de création, à renseigner dans le service. |
| `editedAt` | `TimeField` nullable | Date de la dernière modification, si le message a été modifié. |
| `deletedAt` | `TimeField` nullable | Date de suppression logique, si cette stratégie est utilisée. |
| `replyTo` | `ModelField<Message>` nullable | Message auquel celui-ci répond; facultatif. |

Les pièces jointes et réactions sont enregistrées séparément dans `MessageAttachment` et `MessageReaction`.

### `MessageReaction`

Une ligne `MessageReaction` représente la réaction d’un utilisateur à un message. Le champ `reaction` est une chaîne libre dans le modèle actuel.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `message` | `ModelField<Message>` | Message concerné. |
| `user` | `ModelField<User>` | Utilisateur qui a réagi. |
| `reaction` | `TextField` | Valeur de la réaction, vide par défaut. |
| `createdAt` | `TimeField` | Date de création de la réaction, à renseigner. |

### `Media`

`Media` décrit un fichier appartenant à un utilisateur. `MediaType` propose `IMAGE`, `VIDEO` et `DOCUMENT`; le champ `kind` est nullable dans le modèle actuel.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `owner` | `ModelField<User>` | Utilisateur propriétaire du média. |
| `file` | `FileField` | Référence TModeler au fichier. |
| `kind` | `EnumField<MediaType>` nullable | Catégorie du média, si elle est renseignée. |
| `filename` | `TextField` | Nom du fichier, vide par défaut. |
| `mimeType` | `TextField` | Type MIME, vide par défaut. |
| `size` | `IntField` | Taille numérique, `0` par défaut; convenir d’une unité (par exemple les octets) dans les services. |
| `path` | `TextField` | Chemin ou référence textuelle, vide par défaut. Sa durabilité dépend de la manière dont le fichier est stocké. |
| `createdAt` | `TimeField` | Date d’ajout, à renseigner dans le service. |

### `MessageAttachment`

Chaque `MessageAttachment` relie **un message à un média**. Pour joindre plusieurs médias au même message, créer une ligne par média. `position` sert à conserver l’ordre d’affichage, avec `0` comme valeur par défaut.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `message` | `ModelField<Message>` | Message auquel le média est joint. |
| `media` | `ModelField<Media>` | Média associé. |
| `position` | `IntField` | Position du média dans la liste des pièces jointes. |

### `Post`

Une `Post` représente une publication du fil. Elle appartient à un auteur et peut référencer un média existant; une publication sans fichier reste possible.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `author` | `ModelField<User>` | Utilisateur qui a créé la publication. |
| `media` | `ModelField<Media>` nullable | Média associé; facultatif pour permettre une publication avec légende seule. |
| `caption` | `TextField` | Légende de la publication, vide par défaut. |
| `createdAt` | `TimeField` | Date de création, à renseigner dans le service. |
| `editedAt` | `TimeField` nullable | Date de dernière modification de la publication. |
| `deletedAt` | `TimeField` nullable | Date de suppression logique. |

### `PostLike`

Chaque `PostLike` relie un utilisateur à une publication. Le service devra empêcher plusieurs likes actifs pour la même paire publication/utilisateur.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `post` | `ModelField<Post>` | Publication aimée. |
| `user` | `ModelField<User>` | Utilisateur qui a aimé la publication. |
| `createdAt` | `TimeField` | Date de création du like. |

### `PostComment`

Un `PostComment` appartient à une publication. `parent` est facultatif et permet de représenter une réponse à un autre commentaire de cette publication.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `post` | `ModelField<Post>` | Publication commentée. |
| `author` | `ModelField<User>` | Auteur du commentaire. |
| `text` | `TextField` | Texte du commentaire, vide par défaut. |
| `parent` | `ModelField<PostComment>` nullable | Commentaire auquel cette réponse répond. |
| `createdAt` | `TimeField` | Date de création du commentaire. |
| `editedAt` | `TimeField` nullable | Date de dernière modification. |
| `deletedAt` | `TimeField` nullable | Date de suppression logique. |

### `PostCommentLike`

Chaque `PostCommentLike` relie un utilisateur à un commentaire. Le service devra assurer l’unicité logique de cette paire.

| Champ | Type TModeler | Utilisation |
|---|---|---|
| `comment` | `ModelField<PostComment>` | Commentaire aimé. |
| `user` | `ModelField<User>` | Utilisateur qui a aimé le commentaire. |
| `createdAt` | `TimeField` | Date de création du like. |

## Relations entre les modèles

- `User` ↔ `Conversation` : plusieurs-à-plusieurs via `ConversationMember`.
- `Conversation` → `Message` : une conversation regroupe plusieurs messages; chaque message référence une conversation.
- `User` → `Message` : un utilisateur peut écrire plusieurs messages; chaque message référence son auteur.
- `Message` → `Message` : `replyTo` est une référence facultative à un message parent.
- `Message` → `MessageReaction` : un message peut avoir plusieurs réactions; chacune référence aussi le `User` qui l’a créée.
- `User` → `Media` : un utilisateur peut posséder plusieurs médias.
- `Message` ↔ `Media` : un message peut être liée à plusieurs médias via `MessageAttachment`; chaque ligne associe un média à un message et porte sa position.
- `User` → `Conversation` (créateur) : `Conversation.createdBy` référence l’utilisateur qui a créé la conversation.
- `User` → `Post` : chaque publication référence son auteur et peut référencer un `Media`.
- `Post` → `PostLike` : une publication peut avoir plusieurs likes, chacun lié à un utilisateur.
- `Post` → `PostComment` : une publication peut avoir plusieurs commentaires; un commentaire peut référencer un commentaire parent.
- `PostComment` → `PostCommentLike` : un commentaire peut avoir plusieurs likes, chacun lié à un utilisateur.

## Sécurité et limites à garder en tête

- `User.password` est actuellement un `TextField` ordinaire.