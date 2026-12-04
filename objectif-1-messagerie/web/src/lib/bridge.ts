import type { AccountBridge, Conversation, Message, MessagingBridge, Post, PostComment, User, VideoBridge } from './types'
import { currentUserId, deleteRecord, readRecords, setCurrentUserId, writeRecord } from './tm'

/** Current actor id consumed by the UI. The real value comes from the TModeler Session model. */
export let ME = 0
const listeners = new Set<() => void>()
const emit = () => listeners.forEach((listener) => listener())
const subscribe = (listener: () => void) => { listeners.add(listener); return () => listeners.delete(listener) }
const now = () => Date.now()
const asJsonList = (value: string | undefined): number[] => {
  try { const parsed: unknown = JSON.parse(value || '[]'); return Array.isArray(parsed) ? parsed.map(Number) : [] } catch { return [] }
}

 type StoredUser = User & { identifier: string; passwordSalt: string; passwordHash: string }
type StoredConversation = Conversation & { ownerId: number; deleted?: boolean }
type StoredMessage = Message & { attachment: string; replyToId: number; reactions: Record<string, number> }
type StoredPost = Post & { mediaUrl: string; mediaType?: 'image' | 'video'; deleted?: boolean }
type StoredComment = PostComment & { parentId: number; deleted?: boolean }
const users = () => readRecords<StoredUser>('users')
const conversations = () => readRecords<StoredConversation>('conversations')
const messages = () => readRecords<StoredMessage>('messages')
const posts = () => readRecords<StoredPost>('posts')
const comments = () => readRecords<StoredComment>('comments')
const actor = () => ME

async function passwordDigest(password: string, salt: string): Promise<string> {
  const bytes = new TextEncoder().encode(`${salt}:${password}`)
  const digest = await crypto.subtle.digest('SHA-256', bytes)
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join('')
}

function createDemoContent(ownerId: number) {
  if (conversations().some((c) => c.ownerId === ownerId)) return
  const examples = [
    { name: 'Awa Traoré', bio: 'Développeuse mobile, Bamako.' },
    { name: 'Kofi Mensah', bio: 'Design et vidéo, Accra.' },
    { name: 'Fatou Diop', bio: 'Étudiante en informatique, Dakar.' },
    { name: 'Équipe NGoma', bio: 'Votre espace de collaboration.' },
  ]
  const others = examples.map((item) => {
    const existing = users().find((u) => u.name === item.name)
    return existing ?? writeRecord('users', { id: 0, ...item, identifier: `demo-${item.name.toLowerCase().replace(/\W+/g, '-')}`, passwordSalt: '', passwordHash: '', joinedAt: now() } as StoredUser)
  })
  const created = examples.map((item, index) => writeRecord('conversations', {
    id: 0, title: item.name, ownerId, unread: index === 0 ? 2 : 0, pinned: index === 0, muted: false, archived: false,
  } as StoredConversation))
  const seededMessages = [
    ['Salut ! Tu as vu le nouveau projet ?', 'On commence demain matin.'],
    ['Bienvenue dans notre espace NGoma.', 'Merci, content d’être là !'],
    ['Tu peux m’envoyer le rapport ?', 'Je te l’envoie dans quelques minutes.'],
    ['On avance ensemble sur le projet.', 'Parfait, je partage les notes ici.'],
  ]
  created.forEach((conversation, index) => {
    const authorId = others[index].id
    seededMessages[index].forEach((text, messageIndex) => writeRecord('messages', {
      id: 0, conversationId: conversation.id, authorId: messageIndex === 0 ? authorId : ownerId,
      text, time: now() - (seededMessages.length - index) * 3_600_000 + messageIndex * 60_000,
      replyToId: 0, attachment: '', reactions: {}, edited: false, deleted: false,
    } as StoredMessage))
  })
  const samplePost = writeRecord('posts', {
    id: 0, authorId: others[0].id, caption: 'Bienvenue sur NGoma 👋 Un espace pour échanger, créer et avancer ensemble.',
    mediaUrl: '', time: now() - 3_600_000, likes: [ownerId], edited: false,
  } as StoredPost)
  writeRecord('comments', {
    id: 0, postId: samplePost.id, authorId: others[1].id, text: 'Hâte de construire la suite avec vous !',
    time: now() - 1_800_000, parentId: 0, edited: false, deleted: false, likes: [],
  } as StoredComment)
}

export class AccountBridgeTModeler implements AccountBridge {
  subscribe = subscribe
  async restoreSession(): Promise<User | null> {
    ME = currentUserId()
    return ME ? users().find((user) => user.id === ME) ?? null : null
  }
  async login(identifier: string, password: string): Promise<User> {
    const account = users().find((user) => user.identifier.toLowerCase() === identifier.trim().toLowerCase())
    if (!account || !account.passwordSalt || await passwordDigest(password, account.passwordSalt) !== account.passwordHash) {
      throw new Error('Identifiant ou mot de passe incorrect.')
    }
    ME = account.id
    setCurrentUserId(ME)
    emit()
    return account
  }
  async register(name: string, identifier: string, password: string): Promise<User> {
    const cleanName = name.trim()
    const cleanIdentifier = identifier.trim().toLowerCase()
    if (!cleanName || !cleanIdentifier || password.length < 6) throw new Error('Saisissez un nom, un identifiant et un mot de passe d’au moins 6 caractères.')
    if (users().some((user) => user.identifier.toLowerCase() === cleanIdentifier)) throw new Error('Un compte utilise déjà cet identifiant.')
    const salt = crypto.randomUUID()
    const user = writeRecord('users', {
      id: 0, name: cleanName, bio: '', joinedAt: now(), identifier: cleanIdentifier,
      passwordSalt: salt, passwordHash: await passwordDigest(password, salt),
    } as StoredUser)
    ME = user.id
    setCurrentUserId(ME)
    createDemoContent(ME)
    emit()
    return user
  }
  async logout() { ME = 0; setCurrentUserId(0); emit() }
  users(query = '') {
    const q = query.trim().toLowerCase()
    return users().filter((user) => !q || user.name.toLowerCase().includes(q) || user.bio?.toLowerCase().includes(q))
  }
  user(id: number) { return users().find((user) => user.id === id) }
  updateProfile(patch: { name?: string; bio?: string }) {
    const me = this.user(ME)
    if (!me) return
    writeRecord('users', { ...users().find((u) => u.id === ME)!, ...patch, name: (patch.name ?? me.name).trim() || me.name })
    emit()
  }
  async deleteAccount() {
    const account = users().find((user) => user.id === ME)
    if (account) deleteRecord('users', account.id)
    await this.logout()
  }
}

export class MessagingBridgeTModeler implements MessagingBridge {
  subscribe = subscribe
  conversations(): Conversation[] { return conversations().filter((c) => c.ownerId === actor() && !c.deleted) }
  messages(conversationId: number): Message[] {
    return messages().filter((message) => message.conversationId === conversationId).sort((a, b) => a.time - b.time)
  }
  lastMessage(conversationId: number) { return this.messages(conversationId).filter((message) => !message.deleted).at(-1) }
  send(conversationId: number, text: string, opts?: { replyToId?: number; attachment?: string }) {
    writeRecord('messages', { id: 0, conversationId, authorId: actor(), text: text.trim(), time: now(), replyToId: opts?.replyToId ?? 0, attachment: opts?.attachment ?? '', reactions: {}, edited: false, deleted: false } as StoredMessage)
    emit()
  }
  edit(messageId: number, text: string) {
    const item = messages().find((message) => message.id === messageId && message.authorId === actor())
    if (item) writeRecord('messages', { ...item, text: text.trim(), edited: true })
    emit()
  }
  remove(messageId: number) {
    const item = messages().find((message) => message.id === messageId && message.authorId === actor())
    if (item) writeRecord('messages', { ...item, text: '', attachment: '', deleted: true })
    emit()
  }
  react(messageId: number, emoji: string) {
    const item = messages().find((message) => message.id === messageId)
    if (!item) return
    writeRecord('messages', { ...item, reactions: { ...item.reactions, [emoji]: (item.reactions[emoji] ?? 0) + 1 } })
    emit()
  }
  markRead(conversationId: number) {
    const item = conversations().find((conversation) => conversation.id === conversationId)
    if (item?.unread) writeRecord('conversations', { ...item, unread: 0 })
    emit()
  }
  private patchConversation(id: number, patch: Partial<StoredConversation>) {
    const item = conversations().find((conversation) => conversation.id === id && conversation.ownerId === actor())
    if (item) writeRecord('conversations', { ...item, ...patch })
    emit()
  }
  setPinned(id: number, value: boolean) { this.patchConversation(id, { pinned: value }) }
  setMuted(id: number, value: boolean) { this.patchConversation(id, { muted: value }) }
  setArchived(id: number, value: boolean) { this.patchConversation(id, { archived: value }) }
  createConversation(title: string) {
    const item = writeRecord('conversations', { id: 0, title: title.trim(), ownerId: actor(), unread: 0, pinned: false, muted: false, archived: false } as StoredConversation)
    emit()
    return item.id
  }
}

const mediaUrls = new Map<number, string>()
export class VideoBridgeTModeler implements VideoBridge {
  subscribe = subscribe
  posts(): Post[] {
    return posts().filter((post) => !post.deleted).map((post) => ({ ...post, mediaUrl: mediaUrls.get(post.id) ?? post.mediaUrl })).sort((a, b) => b.time - a.time)
  }
  userPosts(userId: number) { return this.posts().filter((post) => post.authorId === userId) }
  publish(input: { caption: string; file?: File }): Post {
    const item = writeRecord('posts', {
      id: 0, authorId: actor(), caption: input.caption.trim(), mediaUrl: '',
      mediaType: input.file?.type.startsWith('image/') ? 'image' : input.file ? 'video' : undefined,
      time: now(), edited: false, likes: [],
    } as StoredPost)
    if (input.file) mediaUrls.set(item.id, URL.createObjectURL(input.file))
    emit()
    return { ...item, mediaUrl: mediaUrls.get(item.id) ?? '' }
  }
  editPost(postId: number, caption: string) {
    const item = posts().find((post) => post.id === postId && post.authorId === actor())
    if (item) writeRecord('posts', { ...item, caption: caption.trim(), edited: true })
    emit()
  }
  removePost(postId: number) {
    const item = posts().find((post) => post.id === postId && post.authorId === actor())
    if (item) {
      deleteRecord('posts', postId)
      comments().filter((comment) => comment.postId === postId).forEach((comment) => deleteRecord('comments', comment.id))
      const url = mediaUrls.get(postId); if (url) URL.revokeObjectURL(url)
      mediaUrls.delete(postId)
    }
    emit()
  }
  toggleLike(postId: number) {
    const item = posts().find((post) => post.id === postId)
    if (item) writeRecord('posts', { ...item, likes: item.likes.includes(actor()) ? item.likes.filter((id) => id !== actor()) : [...item.likes, actor()] })
    emit()
  }
  comments(postId: number) { return comments().filter((comment) => comment.postId === postId).sort((a, b) => a.time - b.time) }
  addComment(postId: number, text: string, parentId?: number) {
    writeRecord('comments', { id: 0, postId, authorId: actor(), text: text.trim(), time: now(), parentId: parentId ?? 0, edited: false, deleted: false, likes: [] } as StoredComment)
    emit()
  }
  editComment(commentId: number, text: string) {
    const item = comments().find((comment) => comment.id === commentId && comment.authorId === actor())
    if (item) writeRecord('comments', { ...item, text: text.trim(), edited: true })
    emit()
  }
  removeComment(commentId: number) {
    const item = comments().find((comment) => comment.id === commentId && comment.authorId === actor())
    if (item) writeRecord('comments', { ...item, text: '', deleted: true })
    emit()
  }
  toggleCommentLike(commentId: number) {
    const item = comments().find((comment) => comment.id === commentId)
    if (item) writeRecord('comments', { ...item, likes: item.likes.includes(actor()) ? item.likes.filter((id) => id !== actor()) : [...item.likes, actor()] })
    emit()
  }
}

export const accountBridge: AccountBridge = new AccountBridgeTModeler()
export const messagingBridge: MessagingBridge = new MessagingBridgeTModeler()
export const videoBridge: VideoBridge = new VideoBridgeTModeler()
export * from './types'
