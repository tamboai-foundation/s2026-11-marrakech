import {
  authenticateUser,
  createUser,
  credentialParameters,
  deleteUser,
  isTModelerReady,
  updateUser,
  users as getUsers,
} from './tm'
import { setME } from './mock'
import type { AccountBridge, User } from './types'

const SESSION_KEY = 'ngoma_tmodeler_user_id'
const CREDENTIAL_SCHEME = 'pbkdf2-sha256'
const CREDENTIAL_ITERATIONS = 210_000

export class TModelerAccountBridge implements AccountBridge {
  private listeners = new Set<() => void>()
  private current: User | null = null
  private userCache: User[] = []

  subscribe(listener: () => void) {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  async restoreSession(): Promise<User | null> {
    if (!isTModelerReady()) return null
    await this.refreshUsers(false)
    const storedId = localStorage.getItem(SESSION_KEY)
    const id = storedId ? Number(storedId) : NaN
    const user = Number.isSafeInteger(id) && id > 0 ? this.userCache.find((candidate) => candidate.id === id) ?? null : null
    if (!user) localStorage.removeItem(SESSION_KEY)
    this.setCurrent(user)
    return user
  }

  async login(identifier: string, password: string): Promise<User> {
    try {
      const cleanIdentifier = normalizeIdentifier(identifier)
      if (!isTModelerReady()) throw new Error('Le core TModeler n’est pas chargé.')
      if (!cleanIdentifier || !password) throw new Error('Saisissez votre identifiant et votre mot de passe.')

      const parameters = await credentialParameters(cleanIdentifier)
      if (!parameters) throw new Error('Identifiant ou mot de passe incorrect.')
      const credential = await deriveCredential(password, parameters)
      const user = await authenticateUser(cleanIdentifier, credential)
      if (!user) throw new Error('Identifiant ou mot de passe incorrect.')
      await this.refreshUsers(false)
      return this.activate(user)
    } catch (error) {
      return this.authFailure(error)
    }
  }

  async register(name: string, identifier: string, password: string): Promise<User> {
    try {
      const cleanName = name.trim()
      const cleanIdentifier = normalizeIdentifier(identifier)
      if (!isTModelerReady()) throw new Error('Le core TModeler n’est pas chargé.')
      if (!cleanName || !cleanIdentifier || !password) {
        throw new Error('Renseignez votre nom, votre identifiant et votre mot de passe.')
      }

      const parameters = `${CREDENTIAL_SCHEME}$${CREDENTIAL_ITERATIONS}$${createSalt()}`
      const credential = await deriveCredential(password, parameters)
      if (!await createUser(cleanName, cleanIdentifier, credential)) {
        throw new Error('Cet identifiant est déjà utilisé.')
      }

      const user = await authenticateUser(cleanIdentifier, credential)
      if (!user) throw new Error('Le compte a été créé, mais la connexion a échoué.')
      await this.refreshUsers(false)
      return this.activate(user)
    } catch (error) {
      return this.authFailure(error)
    }
  }

  async logout(): Promise<void> {
    localStorage.removeItem(SESSION_KEY)
    this.userCache = []
    this.setCurrent(null)
  }

  users(query = ''): User[] {
    if (!isTModelerReady()) return []
    const normalizedQuery = query.trim().toLowerCase()
    return this.userCache.filter((user) =>
      !normalizedQuery || user.name.toLowerCase().includes(normalizedQuery) || (user.bio ?? '').toLowerCase().includes(normalizedQuery),
    )
  }

  user(id: number): User | undefined {
    return this.userCache.find((candidate) => candidate.id === id)
  }

  updateProfile(patch: { name?: string; bio?: string }): void {
    if (!this.current) return
    const name = (patch.name ?? this.current.name).trim()
    const bio = patch.bio ?? this.current.bio ?? ''
    if (!name) {
      this.showError('Le nom ne peut pas être vide.')
      return
    }

    const userId = this.current.id
    void updateUser(userId, name, bio)
      .then(async (updated) => {
        if (!updated) {
          this.showError('Le profil n’a pas pu être enregistré.')
          return
        }
        await this.refreshUsers(false)
        const refreshed = this.userCache.find((user) => user.id === userId)
        if (this.current?.id === userId && refreshed) this.setCurrent(refreshed)
        else this.emit()
      })
      .catch((error: unknown) => this.showError(errorMessage(error)))
  }

  async deleteAccount(): Promise<void> {
    if (!this.current) return
    if (!await deleteUser(this.current.id)) throw new Error('Le compte n’a pas pu être supprimé.')
    await this.logout()
  }

  private activate(user: User): User {
    localStorage.setItem(SESSION_KEY, String(user.id))
    this.setCurrent(user)
    return user
  }

  private setCurrent(user: User | null) {
    this.current = user
    setME(user?.id ?? 0)
    this.emit()
  }

  private async refreshUsers(emit = true) {
    this.userCache = await getUsers()
    if (emit) this.emit()
  }

  private emit() {
    this.listeners.forEach((listener) => listener())
  }

  private authFailure(error: unknown): User {
    this.showError(errorMessage(error))
    return null as unknown as User
  }

  private showError(message: string) {
    if (typeof window !== 'undefined') window.alert(message)
  }
}

function normalizeIdentifier(identifier: string): string {
  return identifier.trim().toLowerCase()
}

function createSalt(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return toHex(bytes)
}

async function deriveCredential(password: string, parameters: string): Promise<string> {
  const [scheme, iterationValue, saltHex] = parameters.split('$')
  const iterations = Number(iterationValue)
  if (
    scheme !== CREDENTIAL_SCHEME ||
    !Number.isInteger(iterations) ||
    iterations < 100_000 ||
    iterations > 1_000_000 ||
    !/^[0-9a-f]{32}$/i.test(saltHex ?? '')
  ) {
    throw new Error('Les informations de connexion enregistrées sont invalides.')
  }

  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits'])
  const hash = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', hash: 'SHA-256', salt: fromHex(saltHex), iterations },
    key,
    256,
  )
  return `${parameters}$${toHex(new Uint8Array(hash))}`
}

function fromHex(value: string): Uint8Array {
  return Uint8Array.from(value.match(/.{2}/g) ?? [], (byte) => Number.parseInt(byte, 16))
}

function toHex(bytes: Uint8Array): string {
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
}

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : 'Une erreur est survenue pendant l’opération de compte.'
}