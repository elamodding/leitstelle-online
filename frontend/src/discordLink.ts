import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from './game'
import { api } from './lib/api'
import { formatNumber } from './lib/format'
import type { DiscordAccount, DiscordCode } from './lib/types'

const PAUSE_MS = 4_000

const RESULTS: Record<string, { text: string; kind: 'success' | 'error' }> = {
  verknuepft: { text: 'Dein Discord-Konto ist verknüpft. Deine Rollen kommen gleich.', kind: 'success' },
  belohnt: { text: 'Dein Discord-Konto ist verknüpft. Die Credits dafür sind schon auf deinem Konto.', kind: 'success' },
  erlaubt: { text: 'Danke! Der Bot holt dich zurück, falls unser Discord-Server umziehen muss.', kind: 'success' },
  abgebrochen: { text: 'Du hast auf Discord abgebrochen. Es hat sich nichts geändert.', kind: 'error' },
  abgemeldet: { text: 'Melde dich hier an und versuche das Verknüpfen dann noch einmal.', kind: 'error' },
  server: { text: 'Du bist noch nicht auf unserem Discord-Server. Tritt ihm zuerst bei und verknüpfe dann noch einmal.', kind: 'error' },
  anderes: { text: 'Auf Discord bist du gerade mit einem anderen Konto angemeldet. Deine Verknüpfung ist unverändert. Melde dich dort mit dem verknüpften Konto an und versuche es noch einmal.', kind: 'error' },
  fehler: { text: 'Das Verknüpfen hat nicht geklappt. Versuche es noch einmal oder nimm den Weg mit dem Code.', kind: 'error' },
}
/** Womit Discord den Spieler zurückgeschickt hat, steht in der Adresse. */
export const discordResult = (search: string) => RESULTS[new URLSearchParams(search).get('discord') ?? '']

/** Was die Seite von Discord außer dem Namen noch fragt. */
export const RESTORE_HINT = 'Discord fragt dabei auch, ob wir dich einem Server hinzufügen dürfen. Das nutzen wir nur, um dich auf unseren neuen Server zu holen, falls der alte zerstört wird.'

/** Meldung nach dem Verknüpfen. `before` ist der Stand davor. */
export function linkedText(now: DiscordAccount, before?: DiscordAccount) {
  const credits = now.reward ? 0 : before?.reward ?? 0
  return `Mit Discord verknüpft: ${now.name}` + (credits ? `. Du bekommst ${formatNumber(credits)} Credits.` : '')
}

/**
 * Verknüpfung des eigenen Kontos mit Discord. Solange ein Code gilt, fragt die Seite nach, ob er schon eingegeben
 * wurde. Mit `always` fragt sie durchgehend, dann fällt auch auf, wenn die Pflicht endet.
 */
export function useDiscordLink(changed: (now: DiscordAccount, before?: DiscordAccount) => void, always = false) {
  const game = useGame()
  const account = ref<DiscordAccount>()
  const code = ref<DiscordCode>()
  const busy = ref(false)
  const copied = ref(false)
  let timer: ReturnType<typeof setTimeout> | undefined
  let closed = false

  async function look() {
    clearTimeout(timer)
    if (code.value && Date.parse(code.value.expiresAt) < game.serverNow()) code.value = undefined
    const now = await api.discord().catch(() => undefined)
    if (closed) return
    if (now) {
      const before = account.value
      account.value = now
      if (now.name) code.value = undefined
      // Hinweis und Knopf im Spiel sollen gleich dazu passen.
      if (before && before.name !== now.name) void game.loadWorld()
      changed(now, before)
    }
    if (!closed && (always || code.value)) timer = setTimeout(look, PAUSE_MS)
  }
  onMounted(look)
  onBeforeUnmount(() => {
    closed = true
    clearTimeout(timer)
  })

  /** Steht schon ein Code da, will der Spieler einen neuen. Sonst kommt der noch gültige von vorhin. */
  async function request() {
    busy.value = true
    copied.value = false
    const fresh = !!code.value
    code.value = await game.attempt(() => api.discordCode(fresh)) ?? code.value
    busy.value = false
    clearTimeout(timer)
    if (!closed) timer = setTimeout(look, PAUSE_MS)
  }

  async function copy() {
    if (!code.value) return
    copied.value = await navigator.clipboard?.writeText(code.value.code).then(() => true, () => false) ?? false
  }

  /** Zu Discord, von dort geht es nach der Zustimmung von selbst zurück ins Spiel. */
  async function login() {
    busy.value = true
    const page = await game.attempt(api.discordLogin)
    if (page) location.assign(page.url)
    else busy.value = false
  }

  /** Mit „Zurück“ von Discord stellt der Browser die Seite so wieder her, wie sie war. */
  function back(event: PageTransitionEvent) {
    if (event.persisted) busy.value = false
  }
  onMounted(() => window.addEventListener('pageshow', back))
  onBeforeUnmount(() => window.removeEventListener('pageshow', back))

  async function unlink() {
    busy.value = true
    const now = await game.attempt(api.discordUnlink)
    busy.value = false
    if (now) {
      account.value = now
      void game.loadWorld()
    }
    return now
  }

  async function remind(on: boolean) {
    busy.value = true
    const now = await game.attempt(() => api.discordAway(on))
    busy.value = false
    if (now) account.value = now
  }

  async function withdraw() {
    busy.value = true
    const now = await game.attempt(api.discordWithdraw)
    busy.value = false
    if (now) account.value = now
  }

  return { account, code, busy, copied, copy, request, login, unlink, remind, withdraw }
}
