import { DB_NAME } from './config'

type NGomaCore = {
  ngomaInit(dbName: string): boolean
  ngomaRead(kind: string): string
  ngomaWrite(kind: string, payload: string): number
  ngomaDelete(kind: string, id: number): boolean
  ngomaCurrentUser(): number
  ngomaSetCurrentUser(id: number): void
}

let core: NGomaCore | null = null
let initPromise: Promise<boolean> | null = null

export function startTModeler(): Promise<boolean> {
  if (initPromise) return initPromise
  initPromise = (async () => {
    try {
      const load = Object.values(import.meta.glob<{ default?: unknown }>('../core/ngoma-core-web-wasm-js.mjs'))[0]
      if (!load) return false
      const mod = await load()
      const candidate = (mod.default ?? mod) as NGomaCore
      if (!candidate.ngomaInit(DB_NAME)) return false
      core = candidate
      return true
    } catch (error) {
      console.error('Unable to load the TModeler WebAssembly core', error)
      return false
    }
  })()
  return initPromise
}

function ready(): NGomaCore {
  if (!core) throw new Error('TModeler is not ready. Build and sync the Kotlin/Wasm core first.')
  return core
}

export function readRecords<T>(kind: string): T[] {
  const raw = ready().ngomaRead(kind)
  const parsed: unknown = JSON.parse(raw)
  return Array.isArray(parsed) ? parsed as T[] : []
}

export function writeRecord<T extends { id?: number }>(kind: string, value: T): T {
  const id = ready().ngomaWrite(kind, JSON.stringify(value))
  if (!id) throw new Error(`TModeler could not save ${kind}.`)
  return { ...value, id }
}

export function deleteRecord(kind: string, id: number): boolean {
  return ready().ngomaDelete(kind, id)
}

export function currentUserId(): number {
  return ready().ngomaCurrentUser()
}

export function setCurrentUserId(id: number): void {
  ready().ngomaSetCurrentUser(id)
}
