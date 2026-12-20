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
assert.equal(core.ngomaInit('ngoma-post-smoke'), true, 'TModeler should initialize')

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
for (const [name, identifier] of [
  ['Awa', 'awa-post@example.test'],
  ['Kofi', 'kofi-post@example.test'],
  ['Aya', 'aya-post@example.test'],
]) {
  assert.equal(await operation(() => core.ngomaCreateUser(name, identifier, credential)), true)
}
const users = JSON.parse(await operation(() => core.ngomaUsers()))
const awa = users.find((user) => user.name === 'Awa')
const kofi = users.find((user) => user.name === 'Kofi')
const aya = users.find((user) => user.name === 'Aya')
assert.ok(awa?.id && kofi?.id && aya?.id, 'test users should be created')

assert.equal(await operation(() => core.ngomaPublishPost(awa.id, '   ')), 0, 'empty text-only posts must be rejected')
const textPostId = await operation(() => core.ngomaPublishPost(awa.id, '  Une publication texte  '))
assert.ok(textPostId > 0)
assert.equal(await operation(() => core.ngomaPublishPost(99999, 'Intrusion')), 0, 'unknown authors must be rejected')

const mediaPostId = await operation(() => core.ngomaPublishPostWithMedia(
  awa.id,
  'Une photo',
  'photo.png',
  'image/png',
  '[0,1,127,128,255]',
))
assert.ok(mediaPostId > 0, 'image posts should be created')
const videoPostId = await operation(() => core.ngomaPublishPostWithMedia(
  awa.id,
  '',
  'clip.mp4',
  'video/mp4',
  '[1,2,3]',
))
assert.ok(videoPostId > 0, 'media-only posts should be accepted')
assert.equal(await operation(() => core.ngomaPublishPostWithMedia(
  awa.id,
  'Not an image or video',
  'file.txt',
  'text/plain',
  '[1]',
)), 0, 'document uploads are not post media')

let feed = JSON.parse(await operation(() => core.ngomaPosts(kofi.id)))
assert.equal(feed.length, 3)
assert.equal(JSON.parse(await operation(() => core.ngomaPosts(99999))).length, 0, 'unknown viewers must not read the feed')
let textPost = feed.find((post) => post.id === textPostId)
const mediaPost = feed.find((post) => post.id === mediaPostId)
const videoPost = feed.find((post) => post.id === videoPostId)
assert.equal(textPost.caption, 'Une publication texte')
assert.equal(textPost.mediaUrl, '')
assert.equal(mediaPost.mediaType, 'image')
assert.ok(mediaPost.mediaId > 0)
assert.equal(videoPost.mediaType, 'video')
assert.equal(JSON.parse(await operation(() => core.ngomaUserPosts(awa.id, kofi.id))).length, 3)
assert.equal(JSON.parse(await operation(() => core.ngomaUserPosts(awa.id, 99999))).length, 0)

const media = JSON.parse(await operation(() => core.ngomaReadMedia(mediaPost.mediaId, kofi.id)))
assert.deepEqual(media.bytes, [0, 1, 127, 128, 255], 'post media bytes should round-trip for a feed viewer')
assert.equal(await operation(() => core.ngomaReadMedia(mediaPost.mediaId, 99999)), '', 'unknown users must not read post media')

assert.equal(await operation(() => core.ngomaEditPost(textPostId, kofi.id, 'Non autorisé')), false)
assert.equal(await operation(() => core.ngomaEditPost(textPostId, awa.id, 'Titre modifié')), true)
assert.equal(await operation(() => core.ngomaEditPost(textPostId, awa.id, '   ')), false, 'text-only post captions cannot be emptied')
assert.equal(await operation(() => core.ngomaEditPost(mediaPostId, awa.id, '   ')), true, 'media-only post captions may be empty')
assert.equal(await operation(() => core.ngomaTogglePostLike(textPostId, kofi.id)), true)
assert.equal(await operation(() => core.ngomaTogglePostLike(textPostId, kofi.id)), true, 'a repeated like toggles off')
assert.equal(await operation(() => core.ngomaTogglePostLike(textPostId, kofi.id)), true)
feed = JSON.parse(await operation(() => core.ngomaPosts(kofi.id)))
textPost = feed.find((post) => post.id === textPostId)
assert.deepEqual(textPost.likes, [kofi.id])
assert.equal(textPost.edited, true)

const rootCommentId = await operation(() => core.ngomaAddPostComment(textPostId, kofi.id, ' Commentaire ' , 0))
assert.ok(rootCommentId > 0)
const replyId = await operation(() => core.ngomaAddPostComment(textPostId, aya.id, 'Réponse', rootCommentId))
assert.ok(replyId > 0)
assert.equal(await operation(() => core.ngomaAddPostComment(textPostId, awa.id, 'Réponse imbriquée', replyId)), 0)
assert.equal(await operation(() => core.ngomaAddPostComment(mediaPostId, awa.id, 'Mauvais parent', rootCommentId)), 0)
assert.equal(await operation(() => core.ngomaAddPostComment(textPostId, awa.id, '   ', 0)), 0)
assert.equal(await operation(() => core.ngomaEditPostComment(rootCommentId, awa.id, 'Non autorisé')), false)
assert.equal(await operation(() => core.ngomaEditPostComment(rootCommentId, kofi.id, 'Commentaire modifié')), true)
assert.equal(await operation(() => core.ngomaTogglePostCommentLike(rootCommentId, aya.id)), true)
let comments = JSON.parse(await operation(() => core.ngomaPostComments(textPostId, awa.id)))
assert.equal(comments.length, 2)
assert.equal(comments[0].text, 'Commentaire modifié')
assert.equal(comments[0].edited, true)
assert.deepEqual(comments[0].likes, [aya.id])
assert.equal(comments[1].parentId, rootCommentId)
assert.equal(await operation(() => core.ngomaPostComments(textPostId, 99999)), '[]')
assert.equal(await operation(() => core.ngomaDeletePostComment(rootCommentId, awa.id)), false)
assert.equal(await operation(() => core.ngomaDeletePostComment(rootCommentId, kofi.id)), true)
assert.equal(await operation(() => core.ngomaTogglePostCommentLike(rootCommentId, aya.id)), false)
comments = JSON.parse(await operation(() => core.ngomaPostComments(textPostId, aya.id)))
assert.equal(comments[0].deleted, true)
assert.equal(comments[0].text, '')
assert.deepEqual(comments[0].likes, [])

assert.equal(await operation(() => core.ngomaDeletePost(mediaPostId, kofi.id)), false)
assert.equal(await operation(() => core.ngomaDeletePost(mediaPostId, awa.id)), true)
assert.equal(await operation(() => core.ngomaDeletePost(mediaPostId, awa.id)), false, 'deleted posts cannot be deleted twice')
feed = JSON.parse(await operation(() => core.ngomaPosts(awa.id)))
assert.equal(feed.some((post) => post.id === mediaPostId), false)
assert.equal(await operation(() => core.ngomaReadMedia(mediaPost.mediaId, kofi.id)), '', 'media for deleted posts is no longer readable')
assert.equal(await operation(() => core.ngomaPostComments(textPostId, awa.id)).then(JSON.parse).then((items) => items.length), 2)
assert.equal(await operation(() => core.ngomaDeletePost(textPostId, awa.id)), true)
assert.equal(await operation(() => core.ngomaPostComments(textPostId, awa.id)), '[]', 'deleted post comments are hidden')

console.log('Post core smoke test passed: feed, publication, media access, edits, likes, comments, replies, authorization, and deletion.')
