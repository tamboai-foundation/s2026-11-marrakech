import type { AccountBridge, MessagingBridge, VideoBridge } from './types'
import { AccountBridgeTModeler, MessagingBridgeTModeler, VideoBridgeTModeler } from './tmodeler'

// Point de bascule : les ponts réels parlent à TModeler (Kotlin/Wasm). Chacun garde le mock en
// réserve si le core n'a pas pu démarrer, donc l'interface fonctionne dans les deux cas.
export const accountBridge: AccountBridge = new AccountBridgeTModeler()
export const messagingBridge: MessagingBridge = new MessagingBridgeTModeler()
export const videoBridge: VideoBridge = new VideoBridgeTModeler()

export * from './types'
export { ME } from './session'
