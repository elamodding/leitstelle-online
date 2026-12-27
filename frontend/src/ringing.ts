import { computed, onUnmounted, watch } from 'vue'
import { useGame } from './game'
import { viewedPlayer } from './lib/api'
import { isUnanswered } from './lib/call'
import { secondRole } from './lib/second'
import { playRing } from './lib/sound'

const REPEAT_MS = 3000
/** Danach klingelt es stumm weiter, sonst nervt ein bewusst liegen gelassener Notruf. */
const AUDIBLE_MS = 45_000

/** Lässt das Telefon klingeln, solange ein neuer Notruf wartet. Einmal im Spiel einbinden. */
export function useRinging() {
  const game = useGame()
  const recent = (at: string) => game.now - new Date(at).getTime() < AUDIBLE_MS
  const audible = computed(() => game.sound && !secondRole && !viewedPlayer && ([...game.missions.values()].some((m) => isUnanswered(m) && recent(m.createdAt))
    || (game.crewCall?.state === 'RINGING' && recent(game.crewCall.createdAt))))
  let timer: ReturnType<typeof setInterval> | undefined
  watch(audible, (on) => {
    clearInterval(timer)
    if (!on) return
    playRing()
    timer = setInterval(playRing, REPEAT_MS)
  }, { immediate: true })
  onUnmounted(() => clearInterval(timer))
}
