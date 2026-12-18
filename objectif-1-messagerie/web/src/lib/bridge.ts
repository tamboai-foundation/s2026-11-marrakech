import { ME } from './mock'
import { TModelerAccountBridge } from './tmodeler-account'
import { TModelerMessagingBridge } from './tmodeler-messaging'
import { TModelerVideoBridge } from './tmodeler-video'
import type { MessagingBridge, VideoBridge } from './types'

// Les comptes, la messagerie et les publications sont persistés par TModeler.
export const accountBridge = new TModelerAccountBridge()
export const messagingBridge: MessagingBridge = new TModelerMessagingBridge(accountBridge)
export const videoBridge: VideoBridge = new TModelerVideoBridge(accountBridge)

export * from './types'
export { ME } from './mock'
