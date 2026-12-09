// Chargement du core Kotlin/Wasm (TModeler) et adaptation des valeurs échangées avec JavaScript.
// Le core est construit par `npm run core:build` puis copié par `npm run sync:core` dans src/core.
import { DB_NAME } from './config'
import type { Conversation, MediaContent, Message, Post, PostComment, User } from './types'

type NGomaCore = {
  ngomaInit(dbName: string): boolean
  ngomaCreateNote(title: string, content: string): number
  ngomaNoteCount(): number
  ngomaCreateUser(name: string, identifier: string, credential: string): number
  ngomaAuthenticateUser(identifier: string, credential: string): number
  ngomaCredentialParameters(identifier: string): number
  ngomaUsers(): number
  ngomaUser(id: number): number
  ngomaUpdateUser(id: number, name: string, bio: string): number
  ngomaDeleteUser(id: number): number
  ngomaCreateGroupConversation(title: string, creatorId: number): number
  ngomaCreateDirectConversation(userId: number, otherUserId: number): number
  ngomaAddConversationMember(conversationId: number, userId: number, actorId: number): number
  ngomaConversations(userId: number): number
  ngomaConversation(conversationId: number, userId: number): number
  ngomaUpdateConversationTitle(conversationId: number, userId: number, title: string): number
  ngomaMarkConversationRead(conversationId: number, userId: number): number
  ngomaSetConversationPreference(conversationId: number, userId: number, preference: string, value: boolean): number
  ngomaDeleteConversation(conversationId: number, userId: number): number
  ngomaConversationMessages(conversationId: number, userId: number): number
  ngomaSendMessage(conversationId: number, authorId: number, text: string, replyToId: number): number
  ngomaSendMessageWithAttachment(
    conversationId: number,
    authorId: number,
    text: string,
    replyToId: number,
    filename: string,
    mimeType: string,
    bytesJson: string,
  ): number
  ngomaReadMedia(mediaId: number, userId: number): number
  ngomaEditMessage(messageId: number, authorId: number, text: string): number
  ngomaDeleteMessage(messageId: number, authorId: number): number
  ngomaToggleMessageReaction(messageId: number, userId: number, emoji: string): number
  ngomaPosts(viewerId: number): number
  ngomaUserPosts(userId: number, viewerId: number): number
  ngomaPublishPost(authorId: number, caption: string): number
  ngomaPublishPostWithMedia(authorId: number, caption: string, filename: string, mimeType: string, bytesJson: string): number
  ngomaEditPost(postId: number, authorId: number, caption: string): number
  ngomaDeletePost(postId: number, authorId: number): number
  ngomaTogglePostLike(postId: number, userId: number): number
  ngomaPostComments(postId: number, viewerId: number): number
  ngomaAddPostComment(postId: number, authorId: number, text: string, parentId: number): number
  ngomaEditPostComment(commentId: number, authorId: number, text: string): number
  ngomaDeletePostComment(commentId: number, authorId: number): number
  ngomaTogglePostCommentLike(commentId: number, userId: number): number
  ngomaOperationResult(id: number): string
}

let core: NGomaCore | null = null;
let initPromise: Promise<boolean> | null = null;

export function startTModeler(): Promise<boolean> {
  if (initPromise) return initPromise;
  initPromise = (async () => {
    try {
      const load = Object.values(
        import.meta.glob<{ default?: unknown }>(
          "../core/ngoma-core-web-wasm-js.mjs",
        ),
      )[0];
      if (!load) return false;
      const mod = await load();
      const candidate = (mod.default ?? mod) as NGomaCore;
      if (!candidate.ngomaInit(DB_NAME)) return false;
      core = candidate;
      return true;
    } catch (error) {
      console.error("Unable to load the TModeler WebAssembly core", error);
      return false;
    }
  })();
  return initPromise;
}

export function ready(): NGomaCore {
  if (!core)
    throw new Error(
      "TModeler is not ready. Build and sync the Kotlin/Wasm core first.",
    );
  return core;
}

export function isTModelerReady(): boolean {
  return core !== null
}

export function noteCount(): number | null {
  return core ? core.ngomaNoteCount() : null
}

export function createNote(title: string, content: string): boolean {
  if (!core) return false
  core.ngomaCreateNote(title, content)
  return true
}

export function createUser(name: string, identifier: string, credential: string): Promise<boolean> {
  return runOperation(() => ready().ngomaCreateUser(name, identifier, credential))
}

export async function authenticateUser(identifier: string, credential: string): Promise<User | null> {
  const result = await runOperation<string>(() => ready().ngomaAuthenticateUser(identifier, credential))
  return result ? JSON.parse(result) as User : null
}

export function credentialParameters(identifier: string): Promise<string> {
  return runOperation(() => ready().ngomaCredentialParameters(identifier))
}

export async function users(): Promise<User[]> {
  return JSON.parse(await runOperation<string>(() => ready().ngomaUsers())) as User[]
}

export async function user(id: number): Promise<User | undefined> {
  const result = await runOperation<string>(() => ready().ngomaUser(id))
  return result ? JSON.parse(result) as User : undefined
}

export function updateUser(id: number, name: string, bio: string): Promise<boolean> {
  return runOperation(() => ready().ngomaUpdateUser(id, name, bio))
}

export function deleteUser(id: number): Promise<boolean> {
  return runOperation(() => ready().ngomaDeleteUser(id))
}

export function createGroupConversation(title: string, creatorId: number): Promise<number> {
  return runOperation(() => ready().ngomaCreateGroupConversation(title, creatorId))
}

export function createDirectConversation(userId: number, otherUserId: number): Promise<number> {
  return runOperation(() => ready().ngomaCreateDirectConversation(userId, otherUserId))
}

export function addConversationMember(conversationId: number, userId: number, actorId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaAddConversationMember(conversationId, userId, actorId))
}

export async function conversations(userId: number): Promise<Conversation[]> {
  return JSON.parse(await runOperation<string>(() => ready().ngomaConversations(userId))) as Conversation[]
}

export async function conversation(conversationId: number, userId: number): Promise<Conversation | null> {
  const result = await runOperation<string>(() => ready().ngomaConversation(conversationId, userId))
  return result ? JSON.parse(result) as Conversation : null
}

export function updateConversationTitle(conversationId: number, userId: number, title: string): Promise<boolean> {
  return runOperation(() => ready().ngomaUpdateConversationTitle(conversationId, userId, title))
}

export function markConversationRead(conversationId: number, userId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaMarkConversationRead(conversationId, userId))
}

export type ConversationPreference = 'pinned' | 'muted' | 'archived'

export function setConversationPreference(
  conversationId: number,
  userId: number,
  preference: ConversationPreference,
  value: boolean,
): Promise<boolean> {
  return runOperation(() => ready().ngomaSetConversationPreference(conversationId, userId, preference, value))
}

export function deleteConversation(conversationId: number, userId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaDeleteConversation(conversationId, userId))
}

export async function conversationMessages(conversationId: number, userId: number): Promise<Message[]> {
  return JSON.parse(await runOperation<string>(() => ready().ngomaConversationMessages(conversationId, userId))) as Message[]
}

export function sendMessage(
  conversationId: number,
  authorId: number,
  text: string,
  replyToId?: number,
): Promise<number> {
  return runOperation(() => ready().ngomaSendMessage(conversationId, authorId, text, replyToId ?? 0))
}

export function sendMessageWithAttachment(
  conversationId: number,
  authorId: number,
  text: string,
  filename: string,
  mimeType: string,
  bytes: Uint8Array,
  replyToId?: number,
): Promise<number> {
  const bytesJson = JSON.stringify(Array.from(bytes))
  return runOperation(() => ready().ngomaSendMessageWithAttachment(
    conversationId,
    authorId,
    text,
    replyToId ?? 0,
    filename,
    mimeType,
    bytesJson,
  ))
}

export async function readMedia(mediaId: number, userId: number): Promise<MediaContent | null> {
  const result = await runOperation<string>(() => ready().ngomaReadMedia(mediaId, userId))
  if (!result) return null
  const media = JSON.parse(result) as Omit<MediaContent, 'bytes'> & { bytes: number[] }
  return { ...media, bytes: Uint8Array.from(media.bytes) }
}

export function editMessage(messageId: number, authorId: number, text: string): Promise<boolean> {
  return runOperation(() => ready().ngomaEditMessage(messageId, authorId, text))
}

export function deleteMessage(messageId: number, authorId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaDeleteMessage(messageId, authorId))
}

export function toggleMessageReaction(messageId: number, userId: number, emoji: string): Promise<boolean> {
  return runOperation(() => ready().ngomaToggleMessageReaction(messageId, userId, emoji))
}

export async function posts(viewerId: number): Promise<Post[]> {
  return JSON.parse(await runOperation<string>(() => ready().ngomaPosts(viewerId))) as Post[]
}

export async function userPosts(userId: number, viewerId: number): Promise<Post[]> {
  return JSON.parse(await runOperation<string>(() => ready().ngomaUserPosts(userId, viewerId))) as Post[]
}

export function publishPost(authorId: number, caption: string): Promise<number> {
  return runOperation(() => ready().ngomaPublishPost(authorId, caption))
}

export async function publishPostWithMedia(authorId: number, caption: string, file: File): Promise<number> {
  const bytes = new Uint8Array(await file.arrayBuffer())
  return runOperation(() => ready().ngomaPublishPostWithMedia(
    authorId,
    caption,
    file.name,
    file.type,
    JSON.stringify(Array.from(bytes)),
  ))
}

export function editPost(postId: number, authorId: number, caption: string): Promise<boolean> {
  return runOperation(() => ready().ngomaEditPost(postId, authorId, caption))
}

export function deletePost(postId: number, authorId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaDeletePost(postId, authorId))
}

export function togglePostLike(postId: number, userId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaTogglePostLike(postId, userId))
}

export async function postComments(postId: number, viewerId: number): Promise<PostComment[]> {
  return JSON.parse(await runOperation<string>(() => ready().ngomaPostComments(postId, viewerId))) as PostComment[]
}

export function addPostComment(postId: number, authorId: number, text: string, parentId?: number): Promise<number> {
  return runOperation(() => ready().ngomaAddPostComment(postId, authorId, text, parentId ?? 0))
}

export function editPostComment(commentId: number, authorId: number, text: string): Promise<boolean> {
  return runOperation(() => ready().ngomaEditPostComment(commentId, authorId, text))
}

export function deletePostComment(commentId: number, authorId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaDeletePostComment(commentId, authorId))
}

export function togglePostCommentLike(commentId: number, userId: number): Promise<boolean> {
  return runOperation(() => ready().ngomaTogglePostCommentLike(commentId, userId))
}

function runOperation<T>(start: () => number): Promise<T> {
  return new Promise((resolve, reject) => {
    const operationId = start()
    const startedAt = Date.now()

    const poll = () => {
      try {
        const response = ready().ngomaOperationResult(operationId)
        if (response) {
          const result = JSON.parse(response) as { ok: boolean; value?: T; error?: string }
          if (result.ok) resolve(result.value as T)
          else reject(new Error(result.error ?? 'TModeler operation failed'))
          return
        }
        if (Date.now() - startedAt >= 30_000) {
          reject(new Error('TModeler operation timed out'))
          return
        }
        setTimeout(poll, 10)
      } catch (error) {
        reject(error)
      }
    }

    poll()
  })
}