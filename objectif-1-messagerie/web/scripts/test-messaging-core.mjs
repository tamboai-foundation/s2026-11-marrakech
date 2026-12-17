import assert from 'node:assert/strict'

const storage = new Map()
globalThis.localStorage = {
  getItem: (key) => storage.get(key) ?? null,
  setItem: (key, value) => storage.set(key, String(value)),
  removeItem: (key) => storage.delete(key),
  clear: () => storage.clear(),
}
globalThis.addEventListener = () => {}

const module = await import('../src/core/ngoma-core-web-wasm-js.mjs')
const core = module.default ?? module
assert.equal(core.ngomaInit('ngoma-messaging-smoke'), true, 'TModeler should initialize')

async function operation(start) {
  const operationId = start()
  const deadline = Date.now() + 30_000
  while (Date.now() < deadline) {
    const response = core.ngomaOperationResult(operationId)
    if (response) {
      const result = JSON.parse(response)
      if (!result.ok) throw new Error(result.error)
      return result.value
    }
    await new Promise((resolve) => setTimeout(resolve, 10))
  }
  throw new Error('TModeler operation timed out')
}

const credential = 'pbkdf2-sha256$210000$0123456789abcdef0123456789abcdef$0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef'
await operation(() => core.ngomaCreateUser('Awa', 'awa@example.test', credential))
await operation(() => core.ngomaCreateUser('Kofi', 'kofi@example.test', credential))
const users = JSON.parse(await operation(() => core.ngomaUsers()))
const awa = users.find((user) => user.name === 'Awa')
const kofi = users.find((user) => user.name === 'Kofi')
assert.ok(awa?.id && kofi?.id, 'test users should be created')

const conversationId = await operation(() => core.ngomaCreateDirectConversation(awa.id, kofi.id))
assert.ok(conversationId > 0, 'direct conversation should be created')
assert.equal(await operation(() => core.ngomaCreateDirectConversation(kofi.id, awa.id)), conversationId, 'direct creation should be idempotent')
const directConversation = await operation(() => core.ngomaConversation(conversationId, awa.id))
assert.ok(directConversation, `creator should read their direct conversation; got ${JSON.stringify(directConversation)}`)

const awaConversations = JSON.parse(await operation(() => core.ngomaConversations(awa.id)))
const kofiConversations = JSON.parse(await operation(() => core.ngomaConversations(kofi.id)))
assert.equal(awaConversations.length, 1, `creator should see the direct conversation; got ${JSON.stringify(awaConversations)}`)
assert.equal(kofiConversations.length, 1, `recipient should see the direct conversation; got ${JSON.stringify(kofiConversations)}`)
assert.equal(awaConversations[0].title, 'Kofi')
assert.equal(kofiConversations[0].title, 'Awa')
assert.equal(await operation(() => core.ngomaConversationMessages(conversationId, 99999)), '[]', 'non-members must not read messages')

const messageId = await operation(() => core.ngomaSendMessage(conversationId, awa.id, 'Bonjour', 0))
assert.ok(messageId > 0, 'member should be able to send a message')
assert.equal(await operation(() => core.ngomaSendMessage(conversationId, 99999, 'Intrusion', 0)), 0, 'non-member cannot send')
assert.equal(await operation(() => core.ngomaSendMessage(conversationId, kofi.id, 'Réponse', 99999)), 0, 'invalid reply target must be rejected')

let messages = JSON.parse(await operation(() => core.ngomaConversationMessages(conversationId, kofi.id)))
assert.equal(messages.length, 1)
assert.equal(messages[0].text, 'Bonjour')
assert.equal(typeof messages[0].time, 'number', 'message timestamp should be a JS-compatible epoch value')
let kofiConversation = JSON.parse(await operation(() => core.ngomaConversation(conversationId, kofi.id)))
assert.equal(kofiConversation.unread, 1)
assert.equal(await operation(() => core.ngomaMarkConversationRead(conversationId, kofi.id)), true)
kofiConversation = JSON.parse(await operation(() => core.ngomaConversation(conversationId, kofi.id)))
assert.equal(kofiConversation.unread, 0)

const replyId = await operation(() => core.ngomaSendMessage(conversationId, kofi.id, 'Bien reçu', messageId))
assert.ok(replyId > 0)
messages = JSON.parse(await operation(() => core.ngomaConversationMessages(conversationId, awa.id)))
assert.equal(messages[1].replyToId, messageId)
assert.equal(await operation(() => core.ngomaEditMessage(messageId, kofi.id, 'Non autorisé')), false)
assert.equal(await operation(() => core.ngomaEditMessage(messageId, awa.id, 'Bonjour à tous')), true)
assert.equal(await operation(() => core.ngomaToggleMessageReaction(messageId, kofi.id, '👍')), true)
messages = JSON.parse(await operation(() => core.ngomaConversationMessages(conversationId, awa.id)))
assert.deepEqual(messages[0].reactions, { '👍': 1 })
assert.equal(await operation(() => core.ngomaToggleMessageReaction(messageId, kofi.id, '👍')), true, 'same reaction should toggle off')
assert.equal(await operation(() => core.ngomaDeleteMessage(replyId, awa.id)), false)
assert.equal(await operation(() => core.ngomaDeleteMessage(replyId, kofi.id)), true)
messages = JSON.parse(await operation(() => core.ngomaConversationMessages(conversationId, awa.id)))
assert.equal(messages[1].deleted, true)
assert.equal(messages[1].text, '')

const attachmentMessageId = await operation(() => core.ngomaSendMessageWithAttachment(
  conversationId,
  awa.id,
  '',
  0,
  'photo.png',
  'image/png',
  '[0,1,127,128,255]',
))
assert.ok(attachmentMessageId > 0, 'members should be able to send a file without text')
let attachmentMessages = JSON.parse(await operation(() => core.ngomaConversationMessages(conversationId, awa.id)))
const attachmentMessage = attachmentMessages.find((message) => message.id === attachmentMessageId)
assert.equal(attachmentMessage.attachment, 'photo.png')
assert.equal(attachmentMessage.attachments.length, 1)
const mediaId = attachmentMessage.attachments[0].mediaId
assert.equal(attachmentMessage.attachments[0].mimeType, 'image/png')
assert.equal(attachmentMessage.attachments[0].size, 5)
const media = JSON.parse(await operation(() => core.ngomaReadMedia(mediaId, awa.id)))
assert.deepEqual(media.bytes, [0, 1, 127, 128, 255], 'media bytes should round-trip exactly')
assert.equal(await operation(() => core.ngomaReadMedia(mediaId, 99999)), '', 'non-members must not read media')
assert.equal(await operation(() => core.ngomaSendMessageWithAttachment(
  conversationId,
  99999,
  '',
  0,
  'unauthorized.txt',
  'text/plain',
  '[1]',
)), 0, 'non-members must not upload media into a conversation')
assert.equal(await operation(() => core.ngomaDeleteMessage(attachmentMessageId, awa.id)), true)
assert.equal(await operation(() => core.ngomaReadMedia(mediaId, awa.id)), '', 'deleting a message should remove its media')

assert.equal(await operation(() => core.ngomaSetConversationPreference(conversationId, awa.id, 'pinned', true)), true)
assert.equal(await operation(() => core.ngomaSetConversationPreference(conversationId, awa.id, 'unknown', true)), false)
let awaConversation = JSON.parse(await operation(() => core.ngomaConversation(conversationId, awa.id)))
assert.equal(awaConversation.pinned, true)
assert.equal(awaConversation.archived, false)
assert.equal(await operation(() => core.ngomaSetConversationPreference(conversationId, awa.id, 'archived', true)), true)
awaConversation = JSON.parse(await operation(() => core.ngomaConversation(conversationId, awa.id)))
assert.equal(awaConversation.archived, true)
assert.equal(awaConversation.pinned, false, 'archiving a pinned conversation should unpin it')
assert.equal(await operation(() => core.ngomaSetConversationPreference(conversationId, awa.id, 'pinned', true)), true)
awaConversation = JSON.parse(await operation(() => core.ngomaConversation(conversationId, awa.id)))
assert.equal(awaConversation.pinned, true)
assert.equal(awaConversation.archived, false, 'pinning an archived conversation should unarchive it')
assert.equal(await operation(() => core.ngomaUpdateConversationTitle(conversationId, kofi.id, 'Renommée')), false)

const groupId = await operation(() => core.ngomaCreateGroupConversation('Équipe', awa.id))
assert.ok(groupId > 0)
const beforeKofiJoined = await operation(() => core.ngomaSendMessage(groupId, awa.id, 'Historique du groupe', 0))
assert.ok(beforeKofiJoined > 0)
assert.equal(await operation(() => core.ngomaAddConversationMember(groupId, kofi.id, 99999)), false)
assert.equal(await operation(() => core.ngomaAddConversationMember(groupId, kofi.id, awa.id)), true)
assert.equal(await operation(() => core.ngomaAddConversationMember(groupId, kofi.id, awa.id)), false, 'duplicate membership should be rejected')
assert.equal(JSON.parse(await operation(() => core.ngomaConversation(groupId, kofi.id))).unread, 0, 'messages sent before joining are not unread')
const groupAttachmentMessageId = await operation(() => core.ngomaSendMessageWithAttachment(
  groupId,
  awa.id,
  'Fichier du groupe',
  0,
  'rapport.txt',
  'text/plain',
  '[9,8]',
))
const groupMessages = JSON.parse(await operation(() => core.ngomaConversationMessages(groupId, awa.id)))
const groupMediaId = groupMessages.find((message) => message.id === groupAttachmentMessageId).attachments[0].mediaId
await new Promise((resolve) => setTimeout(resolve, 5))
assert.ok(await operation(() => core.ngomaSendMessage(groupId, awa.id, 'Nouveau message', 0)) > 0)
assert.equal(JSON.parse(await operation(() => core.ngomaConversation(groupId, kofi.id))).unread, 2)
assert.equal(await operation(() => core.ngomaUpdateConversationTitle(groupId, awa.id, 'Équipe NGoma')), true)
assert.equal(JSON.parse(await operation(() => core.ngomaConversation(groupId, kofi.id))).title, 'Équipe NGoma')
assert.equal(await operation(() => core.ngomaDeleteConversation(groupId, kofi.id)), false)
assert.equal(await operation(() => core.ngomaDeleteConversation(groupId, awa.id)), true)
assert.equal(await operation(() => core.ngomaConversation(groupId, awa.id)), '')
assert.equal(await operation(() => core.ngomaReadMedia(groupMediaId, awa.id)), '', 'deleting a conversation should remove its media')

console.log('Messaging core smoke test passed: conversations, membership, messages, attachments, media access, cleanup, reactions, and read state.')