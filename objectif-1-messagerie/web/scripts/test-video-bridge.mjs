import assert from 'node:assert/strict'
import { createServer } from 'vite'

const storage = new Map()
globalThis.localStorage = {
  getItem: (key) => storage.get(key) ?? null,
  setItem: (key, value) => storage.set(key, String(value)),
  removeItem: (key) => storage.delete(key),
  clear: () => storage.clear(),
}
globalThis.addEventListener = () => {}

const server = await createServer({ server: { middlewareMode: true }, appType: 'custom' })

async function waitFor(check, description) {
  const deadline = Date.now() + 30_000
  while (Date.now() < deadline) {
    const result = await check()
    if (result) return result
    await new Promise((resolve) => setTimeout(resolve, 10))
  }
  throw new Error(`Timed out waiting for ${description}`)
}

try {
  const mock = await server.ssrLoadModule('/src/lib/mock.ts')
  const { TModelerVideoBridge } = await server.ssrLoadModule('/src/lib/tmodeler-video.ts')
  const user = { id: 41 }
  let nextPostId = 1
  let nextCommentId = 1
  let nextMediaId = 1
  const postRecords = []
  const commentRecords = []
  const mediaRecords = new Map()
  const api = {
    async posts(viewerId) {
      return viewerId > 0 ? postRecords.filter((post) => !post.deleted).map((post) => ({ ...post, likes: [...post.likes] })) : []
    },
    async publishPost(authorId, caption) {
      const post = { id: nextPostId++, authorId, caption, mediaUrl: '', time: Date.now(), likes: [] }
      postRecords.push(post)
      return post.id
    },
    async publishPostWithMedia(authorId, caption, file) {
      const mediaId = nextMediaId++
      const post = {
        id: nextPostId++, authorId, caption, mediaUrl: '', mediaId,
        mediaType: file.type.startsWith('image/') ? 'image' : 'video', time: Date.now(), likes: [],
      }
      mediaRecords.set(mediaId, {
        id: mediaId, filename: file.name, mimeType: file.type, size: file.size,
        kind: post.mediaType, bytes: new Uint8Array(await file.arrayBuffer()),
      })
      postRecords.push(post)
      return post.id
    },
    async readMedia(mediaId, userId) {
      const media = mediaRecords.get(mediaId)
      return userId > 0 && media ? { ...media, bytes: media.bytes.slice() } : null
    },
    async editPost(postId, authorId, caption) {
      const post = postRecords.find((candidate) => candidate.id === postId && candidate.authorId === authorId && !candidate.deleted)
      if (!post) return false
      post.caption = caption
      post.edited = true
      return true
    },
    async deletePost(postId, authorId) {
      const post = postRecords.find((candidate) => candidate.id === postId && candidate.authorId === authorId && !candidate.deleted)
      if (!post) return false
      post.deleted = true
      return true
    },
    async togglePostLike(postId, userId) {
      const post = postRecords.find((candidate) => candidate.id === postId && !candidate.deleted)
      if (!post || userId <= 0) return false
      post.likes = post.likes.includes(userId) ? post.likes.filter((id) => id !== userId) : [...post.likes, userId]
      return true
    },
    async postComments(postId, viewerId) {
      return viewerId > 0 ? commentRecords.filter((comment) => comment.postId === postId).map((comment) => ({ ...comment, likes: [...comment.likes] })) : []
    },
    async addPostComment(postId, authorId, text, parentId) {
      const comment = { id: nextCommentId++, postId, authorId, text, time: Date.now(), parentId, likes: [] }
      commentRecords.push(comment)
      return comment.id
    },
    async editPostComment(commentId, authorId, text) {
      const comment = commentRecords.find((candidate) => candidate.id === commentId && candidate.authorId === authorId && !candidate.deleted)
      if (!comment) return false
      comment.text = text
      comment.edited = true
      return true
    },
    async deletePostComment(commentId, authorId) {
      const comment = commentRecords.find((candidate) => candidate.id === commentId && candidate.authorId === authorId && !candidate.deleted)
      if (!comment) return false
      comment.text = ''
      comment.deleted = true
      comment.likes = []
      return true
    },
    async togglePostCommentLike(commentId, userId) {
      const comment = commentRecords.find((candidate) => candidate.id === commentId && !candidate.deleted)
      if (!comment || userId <= 0) return false
      comment.likes = comment.likes.includes(userId) ? comment.likes.filter((id) => id !== userId) : [...comment.likes, userId]
      return true
    },
  }

  const listeners = new Set()
  const accounts = {
    subscribe(listener) {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
    notify() {
      listeners.forEach((listener) => listener())
    },
  }
  mock.setME(user.id)
  const bridge = new TModelerVideoBridge(accounts, api)
  accounts.notify()

  const textPost = bridge.publish({ caption: 'Bridge publication' })
  assert.ok(textPost.id < 0, 'synchronous publish should return a temporary id')
  bridge.toggleLike(textPost.id)
  const persistedTextPost = await waitFor(
    async () => (await api.posts(user.id)).find((post) => post.caption === 'Bridge publication' && post.likes.includes(user.id)),
    'text post and like persistence',
  )
  await waitFor(() => bridge.posts().some((post) => post.id === textPost.id && post.likes.includes(user.id)), 'cached post and optimistic like')

  bridge.addComment(textPost.id, 'Bridge comment')
  const optimisticComment = await waitFor(
    () => bridge.comments(textPost.id).find((comment) => comment.text === 'Bridge comment'),
    'optimistic comment cache',
  )
  await waitFor(
    async () => (await api.postComments(persistedTextPost.id, user.id)).some((comment) => comment.text === 'Bridge comment'),
    'comment persistence',
  )
  bridge.editComment(optimisticComment.id, 'Edited bridge comment')
  await waitFor(
    async () => (await api.postComments(persistedTextPost.id, user.id)).some((comment) => comment.text === 'Edited bridge comment'),
    'comment edit',
  )
  bridge.toggleCommentLike(optimisticComment.id)
  await waitFor(
    async () => (await api.postComments(persistedTextPost.id, user.id)).some(
      (comment) => comment.text === 'Edited bridge comment' && comment.likes.includes(user.id),
    ),
    'comment like',
  )

  const file = new File([Uint8Array.of(0, 1, 127, 255)], 'bridge.png', { type: 'image/png' })
  const mediaPost = bridge.publish({ caption: 'Bridge media', file })
  assert.ok(mediaPost.mediaUrl.startsWith('blob:'), 'optimistic media should have a local preview URL')
  await waitFor(
    () => bridge.posts().find((post) => post.id === mediaPost.id && post.mediaId && post.mediaUrl.startsWith('blob:')),
    'media persistence and URL materialization',
  )

  bridge.removePost(textPost.id)
  await waitFor(() => !bridge.posts().some((post) => post.id === textPost.id), 'post deletion in cache')
  await waitFor(async () => !(await api.posts(user.id)).some((post) => post.caption === 'Bridge publication'), 'post deletion in backend')

  mock.setME(0)
  accounts.notify()
  assert.deepEqual(bridge.posts(), [], 'logout should clear the cached feed')
  console.log('Video bridge smoke test passed: async cache, temporary ids, media URLs, likes, comments, and session cleanup.')
} finally {
  await server.close()
}