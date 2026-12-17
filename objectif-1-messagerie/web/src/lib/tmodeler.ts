// Ponts réels : l'interface React parle à TModeler (Kotlin/Wasm) au lieu des mocks.
//
// Chaque classe délègue au mock correspondant tant que le core n'a pas démarré : l'interface
// reste utilisable même sur un navigateur sans WebAssembly GC. Dès que `getCore()` répond,
// les lectures et les écritures vont dans la base du navigateur (IndexedDB).
import type {
  AccountBridge,
  Conversation,
  Message,
  MessagingBridge,
  Post,
  PostComment,
  User,
  VideoBridge,
} from './types'
import { AccountBridgeMock, MessagingBridgeMock, VideoBridgeMock } from './mock'
import { ME, setMe } from './session'
import { getCore, type NGomaCore } from './tm'

/** Identifiant de l'utilisateur courant, écrit par le pont Account à la connexion. */
const SESSION_KEY = 'ngoma_account_id'
/**
 * Identifiant du compte « principal » : contrairement à la session, il survit à la déconnexion,
 * pour que chaque connexion rouvre le même compte (comme le mock, qui renvoie toujours `ME`).
 */
const MAIN_KEY = 'ngoma_main_id'

/** Lecture sûre d'une liste JSON : tableau vide si le core est absent ou le JSON invalide. */
function readList<T>(json: string | null | undefined): T[] {
  if (!json) return []
  try {
    const value: unknown = JSON.parse(json)
    return Array.isArray(value) ? (value as T[]) : []
  } catch {
    return []
  }
}

/** Lecture sûre d'un objet JSON : `undefined` si le core est absent, vide ou invalide. */
function readOne<T>(json: string | null | undefined): T | undefined {
  if (!json) return undefined
  try {
    const value: unknown = JSON.parse(json)
    return value !== null && typeof value === 'object' && !Array.isArray(value) ? (value as T) : undefined
  } catch {
    return undefined
  }
}

// ------------------------------------------------------------------ Account

export class AccountBridgeTModeler implements AccountBridge {
  private readonly fallback = new AccountBridgeMock()
  private readonly listeners = new Set<() => void>()

  private emit(): void {
    this.listeners.forEach((listener) => listener())
  }

  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => {
      this.listeners.delete(listener)
    }
  }

  /** Id de la session, ou `null` si personne n'est connecté. */
  private get sessionId(): number | null {
    const raw = localStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const id = Number(raw)
    return Number.isFinite(id) ? id : null
  }

  async restoreSession(): Promise<User | null> {
    const core = getCore()
    if (!core) {
      const user = await this.fallback.restoreSession()
      if (user) setMe(user.id)
      return user
    }
    const id = this.sessionId
    if (id == null) return null
    const user = readOne<User>(core.ngomaAccountUser(id))
    if (!user) {
      localStorage.removeItem(SESSION_KEY)
      return null
    }
    setMe(id)
    return user
  }

  async login(identifier: string, password: string): Promise<User> {
    const core = getCore()
    if (!core) {
      const user = await this.fallback.login(identifier, password)
      setMe(user.id)
      this.emit()
      return user
    }
    return this.openOnline(core, identifier)
  }

  async register(name: string, identifier: string, password: string): Promise<User> {
    const core = getCore()
    if (!core) {
      const user = await this.fallback.register(name, identifier, password)
      setMe(user.id)
      this.emit()
      return user
    }
    return this.openOnline(core, name)
  }

  /** Ouvre une session TModeler : on réutilise le compte principal (id conservé entre les sessions). */
  private openOnline(core: NGomaCore, name: string): User {
    const stored = Number(localStorage.getItem(MAIN_KEY) ?? 0)
    const mainId = Number.isFinite(stored) ? stored : 0
    const id = core.ngomaAccountLogin(name, mainId, Date.now())
    localStorage.setItem(MAIN_KEY, String(id))
    localStorage.setItem(SESSION_KEY, String(id))
    setMe(id)
    const user = readOne<User>(core.ngomaAccountUser(id)) ?? {
      id,
      name: name.trim() || 'Moi',
      bio: '',
      joinedAt: Date.now(),
    }
    this.emit()
    return user
  }

  async logout(): Promise<void> {
    const core = getCore()
    if (core) localStorage.removeItem(SESSION_KEY)
    else await this.fallback.logout()
    setMe(1)
    this.emit()
  }

  users(query = ''): User[] {
    const core = getCore()
    return core ? readList<User>(core.ngomaAccountList(query)) : this.fallback.users(query)
  }

  user(id: number): User | undefined {
    const core = getCore()
    return core ? readOne<User>(core.ngomaAccountUser(id)) : this.fallback.user(id)
  }

  updateProfile(patch: { name?: string; bio?: string }): void {
    const core = getCore()
    const id = this.sessionId
    if (!core || id == null) {
      this.fallback.updateProfile(patch)
      this.emit()
      return
    }
    const current = readOne<User>(core.ngomaAccountUser(id))
    if (!current) return
    const name = (patch.name ?? current.name).trim() || current.name
    const bio = (patch.bio ?? current.bio ?? '').trim()
    if (core.ngomaAccountUpdate(id, name, bio)) this.emit()
  }

  async deleteAccount(): Promise<void> {
    const core = getCore()
    const id = this.sessionId
    if (core && id != null) core.ngomaAccountDelete(id)
    else await this.fallback.deleteAccount()
    localStorage.removeItem(MAIN_KEY)
    await this.logout()
  }
}

// ------------------------------------------------------------- Messaging

export class MessagingBridgeTModeler implements MessagingBridge {
  private readonly fallback = new MessagingBridgeMock()
  private readonly listeners = new Set<() => void>()

  private emit(): void {
    this.listeners.forEach((listener) => listener())
  }

  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => {
      this.listeners.delete(listener)
    }
  }

  conversations(): Conversation[] {
    const core = getCore()
    return core ? readList<Conversation>(core.ngomaConvList()) : this.fallback.conversations()
  }

  messages(conversationId: number): Message[] {
    const core = getCore()
    return core ? readList<Message>(core.ngomaMsgList(conversationId)) : this.fallback.messages(conversationId)
  }

  lastMessage(conversationId: number): Message | undefined {
    return [...this.messages(conversationId)].reverse().find((m) => !m.deleted)
  }

  send(conversationId: number, text: string, opts?: { replyToId?: number; attachment?: string }): void {
    const core = getCore()
    if (!core) {
      this.fallback.send(conversationId, text, opts)
      this.emit()
      return
    }
    core.ngomaMsgSend(conversationId, ME, text, opts?.replyToId ?? 0, opts?.attachment ?? '', Date.now())
    this.emit()
  }

  edit(messageId: number, text: string): void {
    const core = getCore()
    if (core) core.ngomaMsgEdit(messageId, text)
    else this.fallback.edit(messageId, text)
    this.emit()
  }

  remove(messageId: number): void {
    const core = getCore()
    if (core) core.ngomaMsgRemove(messageId)
    else this.fallback.remove(messageId)
    this.emit()
  }

  react(messageId: number, emoji: string): void {
    const core = getCore()
    if (core) core.ngomaMsgReact(messageId, emoji)
    else this.fallback.react(messageId, emoji)
    this.emit()
  }

  markRead(conversationId: number): void {
    const core = getCore()
    if (!core) {
      this.fallback.markRead(conversationId)
      this.emit()
      return
    }
    if (!this.conversations().find((c) => c.id === conversationId)?.unread) return
    core.ngomaConvPatch(conversationId, 'unread', 0)
    this.emit()
  }

  private patchFlag(conversationId: number, key: 'pinned' | 'muted' | 'archived', value: boolean): void {
    const core = getCore()
    if (core) core.ngomaConvPatch(conversationId, key, value ? 1 : 0)
    else if (key === 'pinned') this.fallback.setPinned(conversationId, value)
    else if (key === 'muted') this.fallback.setMuted(conversationId, value)
    else this.fallback.setArchived(conversationId, value)
    this.emit()
  }

  setPinned(conversationId: number, value: boolean): void {
    this.patchFlag(conversationId, 'pinned', value)
  }

  setMuted(conversationId: number, value: boolean): void {
    this.patchFlag(conversationId, 'muted', value)
  }

  setArchived(conversationId: number, value: boolean): void {
    this.patchFlag(conversationId, 'archived', value)
  }

  createConversation(title: string): number {
    const core = getCore()
    const id = core ? core.ngomaConvCreate(title) : this.fallback.createConversation(title)
    this.emit()
    return id
  }
}

// ------------------------------------------------------------------ Video

export class VideoBridgeTModeler implements VideoBridge {
  private readonly fallback = new VideoBridgeMock()
  private readonly listeners = new Set<() => void>()

  private emit(): void {
    this.listeners.forEach((listener) => listener())
  }

  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => {
      this.listeners.delete(listener)
    }
  }

  posts(): Post[] {
    const core = getCore()
    return core ? readList<Post>(core.ngomaPostList()) : this.fallback.posts()
  }

  userPosts(userId: number): Post[] {
    return this.posts().filter((p) => p.authorId === userId)
  }

  publish(input: { caption: string; file?: File }): Post {
    const core = getCore()
    if (!core) {
      const post = this.fallback.publish(input)
      this.emit()
      return post
    }
    // Le `File` reste côté React : on n'envoie que son URL d'aperçu, comme le mock.
    const mediaUrl = input.file ? URL.createObjectURL(input.file) : ''
    const mediaType = input.file ? (input.file.type.startsWith('image/') ? 'image' : 'video') : ''
    const json = core.ngomaPostCreate(ME, input.caption.trim(), mediaUrl, mediaType, Date.now())
    this.emit()
    return (
      readOne<Post>(json) ?? {
        id: 0,
        authorId: ME,
        caption: input.caption.trim(),
        mediaUrl,
        mediaType: mediaType === '' ? undefined : (mediaType as 'image' | 'video'),
        time: Date.now(),
        likes: [],
      }
    )
  }

  editPost(postId: number, caption: string): void {
    const core = getCore()
    if (core) core.ngomaPostEdit(postId, caption)
    else this.fallback.editPost(postId, caption)
    this.emit()
  }

  removePost(postId: number): void {
    const core = getCore()
    if (core) core.ngomaPostRemove(postId)
    else this.fallback.removePost(postId)
    this.emit()
  }

  toggleLike(postId: number): void {
    const core = getCore()
    if (core) core.ngomaPostLike(postId, ME)
    else this.fallback.toggleLike(postId)
    this.emit()
  }

  comments(postId: number): PostComment[] {
    const core = getCore()
    if (!core) return this.fallback.comments(postId)
    return readList<PostComment>(core.ngomaCommentList()).filter((c) => c.postId === postId)
  }

  addComment(postId: number, text: string, parentId?: number): void {
    const core = getCore()
    if (core) core.ngomaCommentCreate(postId, ME, text, parentId ?? 0, Date.now())
    else this.fallback.addComment(postId, text, parentId)
    this.emit()
  }

  editComment(commentId: number, text: string): void {
    const core = getCore()
    if (core) core.ngomaCommentEdit(commentId, text)
    else this.fallback.editComment(commentId, text)
    this.emit()
  }

  removeComment(commentId: number): void {
    const core = getCore()
    if (core) core.ngomaCommentRemove(commentId)
    else this.fallback.removeComment(commentId)
    this.emit()
  }

  toggleCommentLike(commentId: number): void {
    const core = getCore()
    if (core) core.ngomaCommentLike(commentId, ME)
    else this.fallback.toggleCommentLike(commentId)
    this.emit()
  }
}
