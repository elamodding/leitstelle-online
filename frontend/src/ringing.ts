import { computed, onUnmounted, watch } from 'vue'
import { useGame } from './game'
import { viewedPlayer } from './lib/api'
import { isUnanswered } from './lib/call'
import { secondRole } from './lib/second'
import { startRinging } from './lib/sound'

/** Danach klingelt es stumm weiter, sonst nervt ein bewusst liegen gelassener Notruf. */
const AUDIBLE_MS = 45_000

/** Lässt das Telefon klingeln, solange ein neuer Notruf wartet. Einmal im Spiel einbinden. */
export function useRinging() {
  const game = useGame()
  const recent = (at: string) => game.now - new Date(at).getTime() < AUDIBLE_MS
  const audible = computed(() => game.sound && !secondRole && !viewedPlayer && ([...game.missions.values()].some((m) => isUnanswered(m) && recent(m.createdAt))
    || (game.crewCall?.state === 'RINGING' && recent(game.crewCall.createdAt))))
  let stop: (() => void) | undefined
  watch(audible, (on) => {
    stop?.()
    stop = on ? startRinging() : undefined
  }, { immediate: true })
  onUnmounted(() => stop?.())
}
