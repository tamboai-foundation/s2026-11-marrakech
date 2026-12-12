// Identité de l'utilisateur courant.
// L'interface (Profile, People, fil de publications) compare les ids à `ME` : comme elle est
// exportée en liaison vivante, la mettre à jour ici suffit à ce que tous les écrans suivent.
export let ME = 1

/** Appelé par le pont Account à la connexion et à la restauration de session. */
export function setMe(id: number): void {
  ME = id
}
