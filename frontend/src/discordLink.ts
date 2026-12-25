import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from './game'
import { api } from './lib/api'
import type { DiscordAccount, DiscordCode } from './lib/types'

const PAUSE_MS = 4_000

/**
 * Verknüpfung des eigenen Kontos mit Discord. Solange ein Code gilt, fragt die Seite nach, ob er schon eingegeben
 * wurde. Mit `always` fragt sie durchgehend, dann fällt auch auf, wenn die Pflicht endet.
 */
export function useDiscordLink(changed: (account: DiscordAccount) => void, always = false) {
  const game = useGame()
  const account = ref<DiscordAccount>()
  const code = ref<DiscordCode>()
  const busy = ref(false)
  let timer: ReturnType<typeof setTimeout> | undefined
  let closed = false

  async function look() {
    clearTimeout(timer)
    if (code.value && Date.parse(code.value.expiresAt) < game.serverNow()) code.value = undefined
    const now = await api.discord().catch(() => undefined)
    if (closed) return
    if (now) {
      account.value = now
      if (now.name) code.value = undefined
      changed(now)
    }
    if (!closed && (always || code.value)) timer = setTimeout(look, PAUSE_MS)
  }
  onMounted(look)
  onBeforeUnmount(() => {
    closed = true
    clearTimeout(timer)
  })

  async function request() {
    busy.value = true
    code.value = await game.attempt(api.discordCode) ?? code.value
    busy.value = false
    clearTimeout(timer)
    if (!closed) timer = setTimeout(look, PAUSE_MS)
  }

  async function unlink() {
    busy.value = true
    const now = await game.attempt(api.discordUnlink)
    busy.value = false
    if (now) account.value = now
    return now
  }

  return { account, code, busy, request, unlink }
}
