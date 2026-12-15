import { ME } from './mock'
import {
  conversationMessages,
  conversations as loadConversations,
  createDirectConversation,
  createGroupConversation,
  deleteMessage,
  editMessage,
  markConversationRead,
  sendMessage,
  sendMessageWithAttachment,
  setConversationPreference,
  toggleMessageReaction,
} from './tm'
import type { AccountBridge, Conversation, Message, MessagingBridge } from './types'

export class TModelerMessagingBridge implements MessagingBridge {
  private listeners = new Set<() => void>()
  private conversationCache: Conversation[] = []
  private messageCache = new Map<number, Message[]>()
  private remoteIdByLocalId = new Map<number, number>()
  private localIdByRemoteId = new Map<number, number>()
  private pendingConversations = new Map<number, Promise<number>>()
  private currentUserId = 0
  private sessionVersion = 0
  private refreshVersion = 0
  private nextTemporaryId = -1

  constructor(private readonly accounts: Pick<AccountBridge, 'subscribe' | 'users'>) {
    this.accounts.subscribe(() => this.accountChanged())
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  conversations(): Conversation[] {
    return this.conversationCache
  }

  messages(conversationId: number): Message[] {
    return this.messageCache.get(conversationId) ?? []
  }

  lastMessage(conversationId: number): Message | undefined {
    return [...this.messages(conversationId)].reverse().find((message) => !message.deleted)
  }

  send(conversationId: number, text: string, opts?: { replyToId?: number; attachment?: string | File }): void {
    const cleanText = text.trim()
    const attachment = opts?.attachment
    if (typeof File !== 'undefined' && attachment instanceof File) {
      this.mutateConversation(conversationId, async (remoteId, userId) => {
        if (attachment.size > 256 * 1024) throw new Error('La pièce jointe dépasse la limite de 256 KiB.')
        const bytes = new Uint8Array(await attachment.arrayBuffer())
        const messageId = await sendMessageWithAttachment(
          remoteId,
          userId,
          cleanText,
          attachment.name,
          attachment.type || 'application/octet-stream',
          bytes,
          opts?.replyToId,
        )
        if (!messageId) throw new Error('La pièce jointe n’a pas pu être enregistrée.')
      })
      return
    }

    if (typeof attachment === 'string' && attachment) {
      console.warn('Seul le nom de la pièce jointe est disponible; transmettez un objet File pour enregistrer son contenu.')
    }
    if (!cleanText) {
      return
    }

    this.mutateConversation(conversationId, async (remoteId, userId) => {
      const messageId = await sendMessage(remoteId, userId, cleanText, opts?.replyToId)
      if (!messageId) throw new Error('Le message n’a pas pu être envoyé.')
    })
  }

  edit(messageId: number, text: string): void {
    this.mutate(async (userId) => {
      if (!await editMessage(messageId, userId, text)) throw new Error('Le message n’a pas pu être modifié.')
    })
  }

  remove(messageId: number): void {
    this.mutate(async (userId) => {
      if (!await deleteMessage(messageId, userId)) throw new Error('Le message n’a pas pu être supprimé.')
    })
  }

  react(messageId: number, emoji: string): void {
    this.mutate(async (userId) => {
      if (!await toggleMessageReaction(messageId, userId, emoji)) throw new Error('La réaction n’a pas pu être enregistrée.')
    })
  }

  markRead(conversationId: number): void {
    this.patchConversation(conversationId, (conversation) => ({ ...conversation, unread: 0 }))
    this.mutateConversation(conversationId, async (remoteId, userId) => {
      if (!await markConversationRead(remoteId, userId)) throw new Error('La conversation n’a pas pu être marquée comme lue.')
    })
  }

  setPinned(conversationId: number, value: boolean): void {
    this.setPreference(conversationId, 'pinned', value)
  }

  setMuted(conversationId: number, value: boolean): void {
    this.setPreference(conversationId, 'muted', value)
  }

  setArchived(conversationId: number, value: boolean): void {
    this.setPreference(conversationId, 'archived', value)
  }

  createConversation(title: string): number {
    const cleanTitle = title.trim()
    if (!cleanTitle || this.currentUserId <= 0) return 0

    const existing = this.conversationCache.find(
      (conversation) => conversation.title.trim().toLocaleLowerCase() === cleanTitle.toLocaleLowerCase(),
    )
    if (existing) return existing.id

    const contact = this.accounts.users().find(
      (user) => user.id !== this.currentUserId && user.name.trim().toLocaleLowerCase() === cleanTitle.toLocaleLowerCase(),
    )
    const create = contact
      ? createDirectConversation(this.currentUserId, contact.id)
      : createGroupConversation(cleanTitle, this.currentUserId)
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    const localId = this.nextTemporaryId--

    this.conversationCache = [
      ...this.conversationCache,
      { id: localId, title: contact?.name ?? cleanTitle, unread: 0, pinned: false, muted: false, archived: false },
    ]
    this.messageCache.set(localId, [])
    this.emit()

    const pending = (async () => {
      const remoteId = await create
      if (!remoteId) throw new Error('La conversation n’a pas pu être créée.')
      if (sessionVersion !== this.sessionVersion || userId !== this.currentUserId) return remoteId

      this.remoteIdByLocalId.set(localId, remoteId)
      this.localIdByRemoteId.set(remoteId, localId)
      try {
        await this.reload()
      } catch (error) {
        this.report(error)
      }
      return remoteId
    })()
    this.pendingConversations.set(localId, pending)
    void pending
      .catch((error: unknown) => {
        if (sessionVersion === this.sessionVersion) {
          this.conversationCache = this.conversationCache.filter((conversation) => conversation.id !== localId)
          this.messageCache.delete(localId)
          this.emit()
        }
        this.report(error)
      })
      .finally(() => {
        if (this.pendingConversations.get(localId) === pending) this.pendingConversations.delete(localId)
      })

    return localId
  }

  private setPreference(conversationId: number, preference: 'pinned' | 'muted' | 'archived', value: boolean) {
    this.patchConversation(conversationId, (conversation) => {
      const updated = { ...conversation, [preference]: value }
      if (value && preference === 'pinned') updated.archived = false
      if (value && preference === 'archived') updated.pinned = false
      return updated
    })
    this.mutateConversation(conversationId, async (remoteId, userId) => {
      if (!await setConversationPreference(remoteId, userId, preference, value)) {
        throw new Error('La préférence de conversation n’a pas pu être enregistrée.')
      }
    })
  }

  private patchConversation(conversationId: number, update: (conversation: Conversation) => Conversation) {
    const updated = this.conversationCache.map((conversation) =>
      conversation.id === conversationId ? update(conversation) : conversation,
    )
    if (updated.some((conversation, index) => conversation !== this.conversationCache[index])) {
      this.conversationCache = updated
      this.emit()
    }
  }

  private accountChanged() {
    const userId = ME
    if (userId === this.currentUserId) {
      if (userId > 0) void this.reload().catch((error: unknown) => this.report(error))
      return
    }

    this.currentUserId = userId
    this.sessionVersion += 1
    this.refreshVersion += 1
    this.conversationCache = []
    this.messageCache.clear()
    this.remoteIdByLocalId.clear()
    this.localIdByRemoteId.clear()
    this.pendingConversations.clear()
    this.emit()
    if (userId > 0) void this.reload().catch((error: unknown) => this.report(error))
  }

  private async reload() {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0) return

    const refreshVersion = ++this.refreshVersion
    const conversations = await loadConversations(userId)
    const messagesByRemoteId = await Promise.all(
      conversations.map(async (conversation) => {
        try {
          return [conversation.id, await conversationMessages(conversation.id, userId)] as const
        } catch (error) {
          this.report(error)
          return [conversation.id, []] as const
        }
      }),
    )

    if (
      sessionVersion !== this.sessionVersion ||
      userId !== this.currentUserId ||
      refreshVersion !== this.refreshVersion
    ) return

    const nextMessages = new Map<number, Message[]>()
    const nextConversations = conversations.map((conversation) => {
      const localId = this.localIdByRemoteId.get(conversation.id) ?? conversation.id
      this.localIdByRemoteId.set(conversation.id, localId)
      this.remoteIdByLocalId.set(localId, conversation.id)
      const messages = messagesByRemoteId.find(([remoteId]) => remoteId === conversation.id)?.[1] ?? []
      nextMessages.set(localId, messages.map((message) => ({ ...message, conversationId: localId })))
      return { ...conversation, id: localId }
    })

    const pendingLocalIds = [...this.pendingConversations.keys()].filter((id) => !this.remoteIdByLocalId.has(id))
    for (const localId of pendingLocalIds) {
      const pendingConversation = this.conversationCache.find((conversation) => conversation.id === localId)
      if (pendingConversation) nextConversations.push(pendingConversation)
      nextMessages.set(localId, this.messageCache.get(localId) ?? [])
    }

    this.conversationCache = nextConversations
    this.messageCache = nextMessages
    this.emit()
  }

  private mutateConversation(
    conversationId: number,
    operation: (remoteId: number, userId: number) => Promise<void>,
  ) {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0) return

    void (async () => {
      const remoteId = await this.resolveRemoteId(conversationId)
      if (sessionVersion !== this.sessionVersion || userId !== this.currentUserId) return
      await operation(remoteId, userId)
      if (sessionVersion === this.sessionVersion && userId === this.currentUserId) await this.reload()
    })().catch((error: unknown) => this.report(error))
  }

  private mutate(operation: (userId: number) => Promise<void>) {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0) return

    void operation(userId)
      .then(() => {
        if (sessionVersion === this.sessionVersion && userId === this.currentUserId) return this.reload()
      })
      .catch((error: unknown) => this.report(error))
  }

  private async resolveRemoteId(localId: number): Promise<number> {
    const pending = this.pendingConversations.get(localId)
    if (pending) await pending
    const remoteId = this.remoteIdByLocalId.get(localId) ?? (localId > 0 ? localId : undefined)
    if (!remoteId) throw new Error('La conversation n’est pas disponible.')
    return remoteId
  }

  private emit() {
    this.listeners.forEach((listener) => listener())
  }

  private report(error: unknown) {
    console.error('TModeler messaging operation failed', error)
  }
}