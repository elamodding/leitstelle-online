import { ref } from 'vue'
import { useGame } from '@/game'
import type { Alliance } from '@/lib/types'

/** Aktionen der Verbundseiten: sperrt die Knöpfe, solange sie laufen, und übernimmt die Antwort. */
export function useAllianceAction() {
  const game = useGame()
  const busy = ref(false)

  /** Für Aufrufe ohne verwertbare Antwort. `true` heißt erfolgreich. */
  async function run(action: () => Promise<unknown>): Promise<boolean> {
    if (busy.value) return false
    busy.value = true
    const ok = await game.attempt(async () => {
      await action()
      return true
    })
    busy.value = false
    return !!ok
  }

  /** Für Aufrufe, die den geänderten Verbund zurückgeben. */
  const update = (action: () => Promise<Alliance>) =>
    run(async () => game.apply({ type: 'alliance.updated', at: '', data: await action() }))

  return { busy, run, update }
}
