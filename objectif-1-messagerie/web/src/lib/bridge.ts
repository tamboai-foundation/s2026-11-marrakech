import { MessagingBridgeMock, VideoBridgeMock } from './mock'
import { TModelerAccountBridge } from './tmodeler-account'
import type { MessagingBridge, VideoBridge } from './types'

// Les comptes sont persistés par TModeler; messagerie et vidéos restent en mode démonstration.
export const accountBridge = new TModelerAccountBridge()
export const messagingBridge: MessagingBridge = new MessagingBridgeMock()
export const videoBridge: VideoBridge = new VideoBridgeMock()

export * from './types'
export { ME } from './mock'
