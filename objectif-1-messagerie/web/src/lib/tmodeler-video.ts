import { ME } from './mock'
import {
  addPostComment as savePostComment,
  deletePost as deletePostRecord,
  deletePostComment as deletePostCommentRecord,
  editPost as editPostRecord,
  editPostComment as editPostCommentRecord,
  isTModelerReady,
  postComments as loadPostComments,
  posts as loadPosts,
  publishPost,
  publishPostWithMedia,
  readMedia,
  togglePostCommentLike,
  togglePostLike,
} from './tm'
import type { AccountBridge, Post, PostComment, VideoBridge } from './types'

const MAX_MEDIA_BYTES = 256 * 1024

type VideoApi = {
  addPostComment: typeof savePostComment
  deletePost: typeof deletePostRecord
  deletePostComment: typeof deletePostCommentRecord
  editPost: typeof editPostRecord
  editPostComment: typeof editPostCommentRecord
  postComments: typeof loadPostComments
  posts: typeof loadPosts
  publishPost: typeof publishPost
  publishPostWithMedia: typeof publishPostWithMedia
  readMedia: typeof readMedia
  togglePostCommentLike: typeof togglePostCommentLike
  togglePostLike: typeof togglePostLike
}

const DEFAULT_VIDEO_API: VideoApi = {
  addPostComment: savePostComment,
  deletePost: deletePostRecord,
  deletePostComment: deletePostCommentRecord,
  editPost: editPostRecord,
  editPostComment: editPostCommentRecord,
  postComments: loadPostComments,
  posts: loadPosts,
  publishPost,
  publishPostWithMedia,
  readMedia,
  togglePostCommentLike,
  togglePostLike,
}

export class TModelerVideoBridge implements VideoBridge {
  private listeners = new Set<() => void>()
  private postCache: Post[] = []
  private commentCache = new Map<number, PostComment[]>()
  private loadedComments = new Set<number>()
  private commentLoads = new Map<number, Promise<void>>()
  private refreshCommentsAfterLoad = new Set<number>()
  private mediaUrls = new Map<number, string>()
  private mediaLoads = new Map<number, Promise<string>>()
  private temporaryUrls = new Map<number, string>()
  private remotePostIdByLocalId = new Map<number, number>()
  private localPostIdByRemoteId = new Map<number, number>()
  private pendingPosts = new Map<number, Promise<number>>()
  private hiddenPostIds = new Set<number>()
  private remoteCommentIdByLocalId = new Map<number, number>()
  private localCommentIdByRemoteId = new Map<number, number>()
  private postIdByCommentId = new Map<number, number>()
  private pendingComments = new Map<number, Promise<number>>()
  private currentUserId = 0
  private sessionVersion = 0
  private feedVersion = 0
  private nextTemporaryPostId = -1
  private nextTemporaryCommentId = -1

  constructor(accounts: Pick<AccountBridge, 'subscribe'>, private readonly api: VideoApi = DEFAULT_VIDEO_API) {
    accounts.subscribe(() => this.accountChanged())
    if (ME > 0 && isTModelerReady()) this.accountChanged()
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  posts(): Post[] {
    return this.postCache
  }

  userPosts(userId: number): Post[] {
    return this.postCache.filter((post) => post.authorId === userId)
  }

  publish(input: { caption: string; file?: File }): Post {
    const userId = this.currentUserId
    const caption = input.caption.trim()
    const file = input.file
    if (userId <= 0 || (!caption && !file) || caption.length > 5_000) return this.emptyPost(userId, caption)
    if (file && (!isSupportedMedia(file) || file.size <= 0 || file.size > MAX_MEDIA_BYTES)) {
      this.report(new Error(`Le fichier doit être une image ou une vidéo de ${MAX_MEDIA_BYTES / 1024} KiB maximum.`))
      return this.emptyPost(userId, caption)
    }

    const id = this.nextTemporaryPostId--
    let mediaUrl = ''
    if (file) {
      try {
        mediaUrl = URL.createObjectURL(file)
        this.temporaryUrls.set(id, mediaUrl)
      } catch (error) {
        this.report(error)
      }
    }
    const post: Post = {
      id,
      authorId: userId,
      caption,
      mediaUrl,
      mediaType: file ? (file.type.startsWith('image/') ? 'image' : 'video') : undefined,
      time: Date.now(),
      likes: [],
    }
    this.postCache = [post, ...this.postCache]
    this.commentCache.set(id, [])
    this.loadedComments.add(id)
    this.emit()

    const sessionVersion = this.sessionVersion
    const pending = (async () => {
      const remoteId = file
        ? await this.api.publishPostWithMedia(userId, caption, file)
        : await this.api.publishPost(userId, caption)
      if (!remoteId) throw new Error('La publication n’a pas pu être enregistrée.')
      if (!this.isCurrent(sessionVersion, userId)) return remoteId

      this.remotePostIdByLocalId.set(id, remoteId)
      this.localPostIdByRemoteId.set(remoteId, id)
      await this.reloadPosts()
      this.releaseTemporaryUrl(id)
      return remoteId
    })()
    this.pendingPosts.set(id, pending)
    void pending
      .catch((error: unknown) => {
        if (this.isCurrent(sessionVersion, userId)) {
          this.postCache = this.postCache.filter((candidate) => candidate.id !== id)
          this.commentCache.delete(id)
          this.loadedComments.delete(id)
          this.releaseTemporaryUrl(id)
          this.emit()
        }
        this.report(error)
      })
      .finally(() => {
        if (this.pendingPosts.get(id) === pending) this.pendingPosts.delete(id)
      })

    return post
  }

  editPost(postId: number, caption: string): void {
    const cleanCaption = caption.trim()
    if (cleanCaption.length > 5_000) return
    this.patchPost(postId, (post) => ({ ...post, caption: cleanCaption, edited: true }))
    this.mutatePost(postId, async (remoteId, userId) => {
      if (!await this.api.editPost(remoteId, userId, cleanCaption)) throw new Error('La publication n’a pas pu être modifiée.')
    })
  }

  removePost(postId: number): void {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0) return
    this.hiddenPostIds.add(postId)
    this.postCache = this.postCache.filter((post) => post.id !== postId)
    this.commentCache.delete(postId)
    this.loadedComments.delete(postId)
    this.emit()
    this.revokeUnusedMediaUrls()

    void (async () => {
      const remoteId = await this.resolvePostId(postId)
      if (!this.isCurrent(sessionVersion, userId)) return
      if (!await this.api.deletePost(remoteId, userId)) throw new Error('La publication n’a pas pu être supprimée.')
      await this.reloadPosts()
      if (this.isCurrent(sessionVersion, userId)) {
        this.remotePostIdByLocalId.delete(postId)
        this.localPostIdByRemoteId.delete(remoteId)
        this.commentCache.set(postId, [])
        this.loadedComments.add(postId)
        this.emit()
        this.hiddenPostIds.delete(postId)
      }
    })().catch((error: unknown) => {
      if (this.isCurrent(sessionVersion, userId)) {
        this.hiddenPostIds.delete(postId)
        void this.reloadPosts().catch((reloadError: unknown) => this.report(reloadError))
        void this.reloadComments(postId, true).catch((reloadError: unknown) => this.report(reloadError))
      }
      this.report(error)
    })
  }

  toggleLike(postId: number): void {
    const userId = this.currentUserId
    if (userId <= 0) return
    this.patchPost(postId, (post) => ({
      ...post,
      likes: post.likes.includes(userId) ? post.likes.filter((id) => id !== userId) : [...post.likes, userId],
    }))
    this.mutatePost(postId, async (remoteId, actorId) => {
      if (!await this.api.togglePostLike(remoteId, actorId)) throw new Error('Le like n’a pas pu être enregistré.')
    }, false)
  }

  comments(postId: number): PostComment[] {
    if (this.currentUserId > 0 && !this.loadedComments.has(postId)) {
      void this.reloadComments(postId).catch((error: unknown) => this.report(error))
    }
    return this.commentCache.get(postId) ?? []
  }

  addComment(postId: number, text: string, parentId?: number): void {
    const userId = this.currentUserId
    const cleanText = text.trim()
    if (userId <= 0 || !cleanText || cleanText.length > 2_000) return

    const id = this.nextTemporaryCommentId--
    const comment: PostComment = { id, postId, authorId: userId, text: cleanText, time: Date.now(), parentId, likes: [] }
    this.commentCache.set(postId, [...(this.commentCache.get(postId) ?? []), comment])
    this.loadedComments.add(postId)
    this.postIdByCommentId.set(id, postId)
    this.emit()

    const sessionVersion = this.sessionVersion
    const pending = (async () => {
      const remotePostId = await this.resolvePostId(postId)
      const remoteParentId = parentId == null ? undefined : await this.resolveCommentId(parentId)
      if (!this.isCurrent(sessionVersion, userId)) return 0
      const remoteId = await this.api.addPostComment(remotePostId, userId, cleanText, remoteParentId)
      if (!remoteId) throw new Error('Le commentaire n’a pas pu être ajouté.')
      if (!this.isCurrent(sessionVersion, userId)) return remoteId
      this.remoteCommentIdByLocalId.set(id, remoteId)
      this.localCommentIdByRemoteId.set(remoteId, id)
      await this.reloadComments(postId, true)
      return remoteId
    })()
    this.pendingComments.set(id, pending)
    void pending
      .catch((error: unknown) => {
        if (this.isCurrent(sessionVersion, userId)) {
          this.commentCache.set(postId, (this.commentCache.get(postId) ?? []).filter((candidate) => candidate.id !== id))
          this.postIdByCommentId.delete(id)
          this.emit()
          void this.reloadComments(postId, true).catch((reloadError: unknown) => this.report(reloadError))
        }
        this.report(error)
      })
      .finally(() => {
        if (this.pendingComments.get(id) === pending) this.pendingComments.delete(id)
      })
  }

  editComment(commentId: number, text: string): void {
    const postId = this.postIdByCommentId.get(commentId)
    const cleanText = text.trim()
    if (postId == null || !cleanText || cleanText.length > 2_000) return
    this.patchComment(postId, commentId, (comment) => ({ ...comment, text: cleanText, edited: true }))
    this.mutateComment(postId, commentId, async (remoteId, userId) => {
      if (!await this.api.editPostComment(remoteId, userId, cleanText)) throw new Error('Le commentaire n’a pas pu être modifié.')
    })
  }

  removeComment(commentId: number): void {
    const postId = this.postIdByCommentId.get(commentId)
    if (postId == null) return
    this.patchComment(postId, commentId, (comment) => ({ ...comment, text: '', deleted: true, likes: [] }))
    this.mutateComment(postId, commentId, async (remoteId, userId) => {
      if (!await this.api.deletePostComment(remoteId, userId)) throw new Error('Le commentaire n’a pas pu être supprimé.')
    })
  }

  toggleCommentLike(commentId: number): void {
    const postId = this.postIdByCommentId.get(commentId)
    const userId = this.currentUserId
    if (postId == null || userId <= 0) return
    this.patchComment(postId, commentId, (comment) => ({
      ...comment,
      likes: comment.likes.includes(userId) ? comment.likes.filter((id) => id !== userId) : [...comment.likes, userId],
    }))
    this.mutateComment(postId, commentId, async (remoteId, actorId) => {
      if (!await this.api.togglePostCommentLike(remoteId, actorId)) throw new Error('Le like du commentaire n’a pas pu être enregistré.')
    })
  }

  private accountChanged() {
    const userId = ME
    if (userId === this.currentUserId) {
      if (userId > 0) void this.reloadPosts().catch((error: unknown) => this.report(error))
      return
    }

    this.currentUserId = userId
    this.sessionVersion += 1
    this.feedVersion += 1
    this.postCache = []
    this.commentCache.clear()
    this.loadedComments.clear()
    this.commentLoads.clear()
    this.refreshCommentsAfterLoad.clear()
    this.remotePostIdByLocalId.clear()
    this.localPostIdByRemoteId.clear()
    this.pendingPosts.clear()
    this.hiddenPostIds.clear()
    this.remoteCommentIdByLocalId.clear()
    this.localCommentIdByRemoteId.clear()
    this.postIdByCommentId.clear()
    this.pendingComments.clear()
    this.revokeAllUrls()
    this.emit()
    if (userId > 0) void this.reloadPosts().catch((error: unknown) => this.report(error))
  }

  private async reloadPosts() {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0) return
    const feedVersion = ++this.feedVersion
    const posts = await this.api.posts(userId)
    const materialized = await Promise.all(posts.map((post) => this.materializePost(post, userId, sessionVersion)))
    if (!this.isCurrent(sessionVersion, userId) || feedVersion !== this.feedVersion) return

    const next = materialized
      .map((post) => {
        const localId = this.localPostIdByRemoteId.get(post.id) ?? post.id
        this.localPostIdByRemoteId.set(post.id, localId)
        this.remotePostIdByLocalId.set(localId, post.id)
        return { ...post, id: localId }
      })
      .filter((post) => !this.hiddenPostIds.has(post.id))
    for (const localId of this.pendingPosts.keys()) {
      const pendingPost = this.postCache.find((post) => post.id === localId)
      if (pendingPost && !this.hiddenPostIds.has(localId) && !next.some((post) => post.id === localId)) next.push(pendingPost)
    }
    this.postCache = next.sort((a, b) => b.time - a.time)
    for (const post of this.postCache) {
      const temporaryUrl = this.temporaryUrls.get(post.id)
      if (temporaryUrl && post.mediaUrl !== temporaryUrl) this.releaseTemporaryUrl(post.id)
    }
    this.revokeUnusedMediaUrls()
    this.emit()
  }

  private async materializePost(post: Post, userId: number, sessionVersion: number): Promise<Post> {
    if (!post.mediaId) return post
    let mediaUrl = ''
    try {
      mediaUrl = await this.mediaUrl(post.mediaId, userId, sessionVersion)
    } catch (error) {
      this.report(error)
    }
    return { ...post, mediaUrl }
  }

  private async mediaUrl(mediaId: number, userId: number, sessionVersion: number): Promise<string> {
    const cached = this.mediaUrls.get(mediaId)
    if (cached) return cached
    const loading = this.mediaLoads.get(mediaId)
    if (loading) return loading

    const request = (async () => {
      const content = await this.api.readMedia(mediaId, userId)
      if (!content || !this.isCurrent(sessionVersion, userId)) return ''
      const bytes = content.bytes.slice().buffer as ArrayBuffer
      const url = URL.createObjectURL(new Blob([bytes], { type: content.mimeType }))
      this.mediaUrls.set(mediaId, url)
      return url
    })()
    this.mediaLoads.set(mediaId, request)
    try {
      return await request
    } finally {
      if (this.mediaLoads.get(mediaId) === request) this.mediaLoads.delete(mediaId)
    }
  }

  private async reloadComments(postId: number, force = false): Promise<void> {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0 || (!force && this.loadedComments.has(postId))) return
    const existing = this.commentLoads.get(postId)
    if (existing) {
      if (force) this.refreshCommentsAfterLoad.add(postId)
      return existing
    }

    const request = (async () => {
      const remotePostId = await this.resolvePostId(postId)
      const comments = await this.api.postComments(remotePostId, userId)
      if (!this.isCurrent(sessionVersion, userId) || this.hiddenPostIds.has(postId)) return
      const loaded = comments.map((comment) => {
        const localId = this.localCommentIdByRemoteId.get(comment.id) ?? comment.id
        this.localCommentIdByRemoteId.set(comment.id, localId)
        this.remoteCommentIdByLocalId.set(localId, comment.id)
        this.postIdByCommentId.set(localId, postId)
        return { ...comment, id: localId, postId }
      })
      const remoteIds = new Set(loaded.map((comment) => comment.id))
      const pending = (this.commentCache.get(postId) ?? []).filter(
        (comment) => this.pendingComments.has(comment.id) && !remoteIds.has(comment.id),
      )
      this.commentCache.set(postId, [...loaded, ...pending].sort((a, b) => a.time - b.time))
      this.loadedComments.add(postId)
      this.emit()
    })()
    this.commentLoads.set(postId, request)
    try {
      await request
    } finally {
      if (this.commentLoads.get(postId) === request) this.commentLoads.delete(postId)
      if (this.refreshCommentsAfterLoad.delete(postId) && this.isCurrent(sessionVersion, userId)) {
        void this.reloadComments(postId, true).catch((error: unknown) => this.report(error))
      }
    }
  }

  private mutatePost(
    postId: number,
    operation: (remoteId: number, userId: number) => Promise<void>,
    reloadAfterSuccess = true,
  ) {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0) return
    void (async () => {
      const remoteId = await this.resolvePostId(postId)
      if (!this.isCurrent(sessionVersion, userId)) return
      await operation(remoteId, userId)
      if (reloadAfterSuccess && this.isCurrent(sessionVersion, userId)) await this.reloadPosts()
    })().catch((error: unknown) => {
      if (this.isCurrent(sessionVersion, userId)) void this.reloadPosts().catch((reloadError: unknown) => this.report(reloadError))
      this.report(error)
    })
  }

  private mutateComment(
    postId: number,
    commentId: number,
    operation: (remoteId: number, userId: number) => Promise<void>,
  ) {
    const userId = this.currentUserId
    const sessionVersion = this.sessionVersion
    if (userId <= 0) return
    void (async () => {
      const remoteId = await this.resolveCommentId(commentId)
      if (!this.isCurrent(sessionVersion, userId)) return
      await operation(remoteId, userId)
      if (this.isCurrent(sessionVersion, userId)) await this.reloadComments(postId, true)
    })().catch((error: unknown) => {
      if (this.isCurrent(sessionVersion, userId)) {
        void this.reloadComments(postId, true).catch((reloadError: unknown) => this.report(reloadError))
      }
      this.report(error)
    })
  }

  private async resolvePostId(localId: number): Promise<number> {
    const pending = this.pendingPosts.get(localId)
    if (pending) await pending
    const remoteId = this.remotePostIdByLocalId.get(localId) ?? (localId > 0 ? localId : undefined)
    if (!remoteId) throw new Error('La publication n’est pas disponible.')
    return remoteId
  }

  private async resolveCommentId(localId: number): Promise<number> {
    const pending = this.pendingComments.get(localId)
    if (pending) await pending
    const remoteId = this.remoteCommentIdByLocalId.get(localId) ?? (localId > 0 ? localId : undefined)
    if (!remoteId) throw new Error('Le commentaire n’est pas disponible.')
    return remoteId
  }

  private patchPost(postId: number, update: (post: Post) => Post) {
    const next = this.postCache.map((post) => post.id === postId ? update(post) : post)
    if (next.some((post, index) => post !== this.postCache[index])) {
      this.postCache = next
      this.emit()
    }
  }

  private patchComment(postId: number, commentId: number, update: (comment: PostComment) => PostComment) {
    const comments = this.commentCache.get(postId) ?? []
    const next = comments.map((comment) => comment.id === commentId ? update(comment) : comment)
    if (next.some((comment, index) => comment !== comments[index])) {
      this.commentCache.set(postId, next)
      this.emit()
    }
  }

  private emptyPost(authorId: number, caption: string): Post {
    return { id: 0, authorId, caption, mediaUrl: '', time: Date.now(), likes: [] }
  }

  private releaseTemporaryUrl(postId: number) {
    const url = this.temporaryUrls.get(postId)
    if (!url) return
    this.temporaryUrls.delete(postId)
    URL.revokeObjectURL(url)
  }

  private revokeUnusedMediaUrls() {
    const usedMediaIds = new Set(this.postCache.flatMap((post) => post.mediaId ? [post.mediaId] : []))
    for (const [mediaId, url] of this.mediaUrls) {
      if (usedMediaIds.has(mediaId)) continue
      URL.revokeObjectURL(url)
      this.mediaUrls.delete(mediaId)
    }
  }

  private revokeAllUrls() {
    for (const url of this.mediaUrls.values()) URL.revokeObjectURL(url)
    for (const url of this.temporaryUrls.values()) URL.revokeObjectURL(url)
    this.mediaUrls.clear()
    this.mediaLoads.clear()
    this.temporaryUrls.clear()
  }

  private isCurrent(sessionVersion: number, userId: number) {
    return sessionVersion === this.sessionVersion && userId === this.currentUserId
  }

  private emit() {
    this.listeners.forEach((listener) => listener())
  }

  private report(error: unknown) {
    console.error('TModeler video operation failed', error)
  }
}

function isSupportedMedia(file: File): boolean {
  return file.type.startsWith('image/') || file.type.startsWith('video/')
}
