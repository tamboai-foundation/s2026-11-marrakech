// Chargement du core Kotlin/Wasm (TModeler) : initialisation seulement + modèle d'exemple Note.
// Le core est construit par `npm run core:build` puis copié par `npm run sync:core` dans src/core.
// Sans lui, l'interface fonctionne quand même avec les mocks.
import { DB_NAME } from './config'

type NGomaCore = {
  ngomaInit(dbName: string): boolean
  ngomaCreateNote(title: string, content: string): number
  ngomaNoteCount(): number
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

export function noteCount(): number | null {
  return core ? core.ngomaNoteCount() : null
}

export function createNote(title: string, content: string): boolean {
  if (!core) return false
  core.ngomaCreateNote(title, content)
  return true
}
