// Chargement du core Kotlin/Wasm (TModeler) et adaptation des valeurs échangées avec JavaScript.
// Le core est construit par `npm run core:build` puis copié par `npm run sync:core` dans src/core.
import { DB_NAME } from './config'
import type { User } from './types'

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