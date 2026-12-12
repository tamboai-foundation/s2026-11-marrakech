// Chargement du core Kotlin/Wasm (TModeler) : initialisation seulement.
// Le core est construit par `npm run core:build` puis copié par `npm run sync:core` dans src/core.
// Sans lui, `startTModeler()` renvoie false et les ponts dégradent proprement (aucune donnée).
import { DB_NAME } from './config'

/**
 * Contrat des fonctions `@JsExport` de NGomaCore.kt.
 * Règle de la frontière JS ↔ Wasm (docs/04-react.md §7) : entrées `String`/`Boolean`/`Double`,
 * sorties `String` JSON, ids en `number`.
 */
export type NGomaCore = {
  ngomaInit(dbName: string, now: number): boolean
  ngomaAccountList(query: string): string
  ngomaAccountUser(id: number): string
  ngomaAccountCreate(name: string, bio: string, now: number): number
  ngomaAccountLogin(name: string, mainId: number, now: number): number
  ngomaAccountUpdate(id: number, name: string, bio: string): boolean
  ngomaAccountDelete(id: number): boolean
  ngomaConvList(): string
  ngomaConvCreate(title: string): number
  ngomaConvPatch(id: number, key: string, value: number): boolean
  ngomaMsgList(conversationId: number): string
  ngomaMsgSend(
    conversationId: number,
    authorId: number,
    text: string,
    replyToId: number,
    attachment: string,
    time: number,
  ): number
  ngomaMsgEdit(id: number, text: string): boolean
  ngomaMsgRemove(id: number): boolean
  ngomaMsgReact(id: number, emoji: string): boolean
  ngomaPostList(): string
  ngomaPostCreate(authorId: number, caption: string, mediaUrl: string, mediaType: string, time: number): string
  ngomaPostEdit(id: number, caption: string): boolean
  ngomaPostRemove(id: number): boolean
  ngomaPostLike(id: number, userId: number): boolean
  ngomaCommentList(): string
  ngomaCommentCreate(postId: number, authorId: number, text: string, parentId: number, time: number): number
  ngomaCommentEdit(id: number, text: string): boolean
  ngomaCommentRemove(id: number): boolean
  ngomaCommentLike(id: number, userId: number): boolean
  ngomaCreateNote(title: string, content: string): number
  ngomaNoteCount(): number
}

let core: NGomaCore | null = null

export async function startTModeler(): Promise<boolean> {
  try {
    // Présent seulement après npm run sync:core : sans lui, aucune erreur, les ponts restent vides
    const load = Object.values(import.meta.glob<{ default?: unknown }>('../core/ngoma-core-web-wasm-js.mjs'))[0]
    if (!load) return false
    const mod = await load()
    const c = (mod.default ?? mod) as NGomaCore
    if (!c.ngomaInit(DB_NAME, Date.now())) return false
    core = c
    return true
  } catch {
    return false
  }
}

/** Le core chargé, ou `null` tant que l'initialisation n'a pas réussi. */
export function getCore(): NGomaCore | null {
  return core
}

export function noteCount(): number | null {
  return core ? core.ngomaNoteCount() : null
}

export function createNote(title: string, content: string): boolean {
  if (!core) return false
  core.ngomaCreateNote(title, content)
  return true
}
