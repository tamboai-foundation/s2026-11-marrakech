import assert from 'node:assert/strict'
import { webcrypto } from 'node:crypto'

const values = new Map()
globalThis.localStorage = {
  getItem: (key) => values.get(key) ?? null,
  setItem: (key, value) => values.set(key, String(value)),
  removeItem: (key) => values.delete(key),
  clear: () => values.clear(),
}
globalThis.addEventListener = () => {}

const module = await import('../src/core/ngoma-core-web-wasm-js.mjs')
const core = module.default ?? module
assert.equal(core.ngomaInit('ngoma-account-smoke'), true, 'TModeler should initialize')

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

const salt = '0123456789abcdef0123456789abcdef'
async function credentialFor(password) {
  const key = await webcrypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits'])
  const saltBytes = Uint8Array.from(salt.match(/.{2}/g), (byte) => Number.parseInt(byte, 16))
  const hash = await webcrypto.subtle.deriveBits(
    { name: 'PBKDF2', hash: 'SHA-256', salt: saltBytes, iterations: 210_000 },
    key,
    256,
  )
  const hashHex = Array.from(new Uint8Array(hash), (byte) => byte.toString(16).padStart(2, '0')).join('')
  return `pbkdf2-sha256$210000$${salt}$${hashHex}`
}

const credential = await credentialFor('smoke-password')
assert.equal(await operation(() => core.ngomaCreateUser('Smoke User', 'SMOKE@example.test', credential)), true)
assert.equal(await operation(() => core.ngomaCreateUser('Duplicate', 'smoke@example.test', credential)), false)
assert.equal(await operation(() => core.ngomaCredentialParameters('smoke@example.test')), `pbkdf2-sha256$210000$${salt}`)

const authenticatedJson = await operation(() => core.ngomaAuthenticateUser('smoke@example.test', credential))
assert.ok(authenticatedJson, 'valid credentials should authenticate')
const user = JSON.parse(authenticatedJson)
assert.ok(user.id > 0, 'user JSON should contain a local id')
const wrongCredential = await credentialFor('wrong-password')
assert.equal(await operation(() => core.ngomaAuthenticateUser('smoke@example.test', wrongCredential)), '')

const users = JSON.parse(await operation(() => core.ngomaUsers()))
assert.equal(users.length, 1)
assert.equal(users[0].name, 'Smoke User')
assert.equal('password' in users[0], false, 'public user JSON must not expose the credential')

assert.equal(await operation(() => core.ngomaUpdateUser(user.id, 'Updated User', 'Updated bio')), true)
assert.deepEqual(JSON.parse(await operation(() => core.ngomaUser(user.id))), {
  id: user.id,
  name: 'Updated User',
  bio: 'Updated bio',
})
assert.equal(await operation(() => core.ngomaUpdateUser(user.id, '  ', 'Ignored')), false)
assert.equal(await operation(() => core.ngomaDeleteUser(user.id)), true)
assert.equal(await operation(() => core.ngomaUser(user.id)), '')
assert.deepEqual(JSON.parse(await operation(() => core.ngomaUsers())), [])

console.log('Account core smoke test passed: create, duplicate, authenticate, read, update, and delete.')