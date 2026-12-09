import { VideoBridgeMock } from './mock'
import { TModelerAccountBridge } from './tmodeler-account'
import { TModelerMessagingBridge } from './tmodeler-messaging'
import type { MessagingBridge, VideoBridge } from './types'

// Les comptes et la messagerie sont persistés par TModeler; les vidéos restent en mode démonstration.
export const accountBridge = new TModelerAccountBridge()
export const messagingBridge: MessagingBridge = new TModelerMessagingBridge(accountBridge)
export const videoBridge: VideoBridge = new VideoBridgeMock()

export * from './types'
export { ME } from './mock'
