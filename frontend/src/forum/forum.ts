import { reactive, ref } from 'vue'
import { ApiError, request } from '@/lib/api'
import { formatDate, formatRelative } from '@/lib/format'
import type { Info } from './types'

const PATH = '/api/v1/forum'
export const api = <T>(method: string, path: string, body?: unknown): Promise<T> => request<T>(method, PATH + path, body)

export const info = ref<Info | null>(null)
export const now = ref(Date.now())
/** Kurze Rückmeldung unten am Rand. */
export const notice = reactive({ text: '', bad: false })
let timer: ReturnType<typeof setTimeout> | undefined
export function tell(text: string, bad = false) {
  Object.assign(notice, { text, bad })
  clearTimeout(timer)
  timer = setTimeout(() => { notice.text = '' }, bad ? 9000 : 4000)
}
export const reason = (error: unknown) => (error instanceof ApiError ? error.message : 'Das hat nicht geklappt.')

/** Führt etwas aus und zeigt einen Fehler an. */
export async function attempt(work: () => Promise<unknown>, done?: string): Promise<boolean> {
  try {
    await work()
    if (done) tell(done)
    return true
  } catch (error) {
    tell(reason(error), true)
    return false
  }
}

export async function loadInfo() {
  info.value = await api<Info>('GET', '/info')
}

const STATE = 'forum-login'
/** Angemeldet wird mit dem Spielkonto. Das Spiel schickt den Browser mit einem Code zurück, der nur zu diesem Zufallswert passt. */
export function signIn() {
  if (!info.value?.game) return tell('Die Adresse des Spiels ist noch nicht eingetragen.', true)
  const state = btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(24)))).replace(/\+/g, '-').replace(/\//g, '_')
  sessionStorage.setItem(STATE, state)
  const path = location.pathname === '/anmelden' ? '/' : location.pathname + location.search
  location.assign(`${info.value.game}/?${new URLSearchParams({ forum: path, state })}`)
}
export async function finishSignIn(code: string, state: string) {
  const kept = sessionStorage.getItem(STATE)
  sessionStorage.removeItem(STATE)
  if (!kept || kept !== state) throw new ApiError(400, 'Diese Anmeldung wurde nicht in diesem Fenster begonnen. Bitte melde dich noch einmal an.')
  await api('POST', '/login', { code, state })
  await loadInfo()
}
export async function signOut() {
  await request('POST', '/api/v1/auth/logout')
  await loadInfo()
}

/** „vor 3 Stunden“, ab einer Woche das Datum. */
export const when = (iso: string) => (now.value - Date.parse(iso) < 7 * 86_400_000 ? formatRelative(iso, now.value) : `am ${formatDate(iso)}`)

/** Zitat für eine Antwort, längere Beiträge gekürzt und ohne Zitate im Zitat. */
export function quote(name: string, text: string): string {
  const own = text.split('\n').filter((line) => !line.startsWith('>')).join('\n').trim()
  const short = own.length > 600 ? `${own.slice(0, 600).trimEnd()} …` : own
  return `> **${name}** schrieb:\n${short.split('\n').map((line) => `> ${line}`).join('\n')}\n\n`
}
