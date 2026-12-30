import type { GameState, Link, Options } from './model.ts'
import type { Press } from './keys.ts'

export const HOME = 'https://leitstelle-live.de'
export type Account = { address?: string; key?: string; player?: string }

const POLL_MS = 2500
/** Nach einem Fehler wird die Pause immer länger. */
const RETRY_MS = [5000, 10_000, 20_000, 30_000]
/** Ohne gültigen Schlüssel lohnt häufiges Fragen nicht. Bei einer kurzen Sperre des Netzes geht es danach von selbst weiter. */
const ENDED_MS = 60_000
const TIMEOUT_MS = 8000

/** Der Schlüssel darf nur verschlüsselt über das Netz gehen. Ausnahme ist ein Spiel auf demselben Rechner. */
export function originOf(typed: string): string | undefined {
  const text = typed.trim() || HOME
  try {
    const url = new URL(/^[a-z]+:\/\//i.test(text) ? text : `https://${text}`)
    const local = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
    if (url.protocol === 'http:' && !local) url.protocol = 'https:'
    return url.protocol === 'https:' || url.protocol === 'http:' ? url.origin : undefined
  } catch {
    return undefined
  }
}

/** Fehler, dessen Text der Spieler lesen darf. */
export class GameError extends Error {
  readonly status: number
  constructor(message: string, status: number) {
    super(message)
    this.status = status
  }
}

/** Verbindung zum Spiel: Schlüssel holen, Stand abfragen, Tasten weiterreichen. */
export class GameLink {
  link: Link = { kind: 'new' }
  private account: Account = {}
  private timer: ReturnType<typeof setTimeout> | undefined
  private failures = 0
  /** Antworten einer früheren Verbindung zählen nicht mehr. */
  private round = 0
  private pressedAt = 0
  private busy = false
  private again = false
  private readonly wanted: () => { visible: boolean; vehicles: string[] }
  private readonly changed: () => void

  constructor(wanted: () => { visible: boolean; vehicles: string[] }, changed: () => void) {
    this.wanted = wanted
    this.changed = changed
  }

  get player() {
    return this.account.player
  }
  get fresh() {
    return Date.now() - this.pressedAt < 4000
  }
  get address() {
    return this.account.address ?? HOME
  }

  use(account: Account) {
    this.account = account
    this.round++
    this.failures = 0
    this.set(account.key ? { kind: 'waiting' } : { kind: 'new' })
    this.wake()
  }

  /** Fragt gleich noch einmal, etwa nach einem Tastendruck. */
  wake(delay = 0) {
    if (!this.account.key) return
    if (this.busy) {
      this.again = true
      return
    }
    clearTimeout(this.timer)
    this.timer = setTimeout(() => void this.poll(), delay)
  }

  private set(link: Link) {
    this.link = link
    this.changed()
  }

  private async poll() {
    const { visible, vehicles } = this.wanted()
    // Liegt keine Taste auf der sichtbaren Seite, hat das Spiel Ruhe. Die nächste sichtbare weckt die Abfrage.
    if (!visible || this.busy) return
    const round = this.round
    this.busy = true
    this.again = false
    let pause = POLL_MS
    try {
      const state = await this.request<GameState>('GET', `/api/v1/deck/state?vehicles=${vehicles.slice(0, 64).join()}`)
      if (round === this.round) {
        this.failures = 0
        this.set({ kind: 'ready', state })
      }
    } catch (error) {
      if (round === this.round) {
        const status = error instanceof GameError ? error.status : 0
        pause = status === 401 ? ENDED_MS : RETRY_MS[Math.min(this.failures++, RETRY_MS.length - 1)]!
        // Ein kurzer Aussetzer lässt den letzten Stand stehen.
        if (status === 401) this.set({ kind: 'ended' })
        else if (this.failures > 1 || this.link.kind !== 'ready') {
          this.set({ kind: 'offline', text: status === 503 ? 'Wartung' : status === 403 ? 'Discord fehlt' : status === 409 ? 'abgeschaltet' : 'Kein Netz' })
        }
      }
    } finally {
      this.busy = false
      this.wake(this.again ? 0 : pause)
    }
  }

  async pair(address: string, code: string, name: string): Promise<Account> {
    const origin = originOf(address)
    if (!origin) throw new GameError('Diese Adresse ist ungültig.', 400)
    const answer = await this.request<{ key: string; player: string }>('POST', '/api/v1/deck/pair', { code, name }, { address: origin })
    return { address: origin, key: answer.key, player: answer.player }
  }

  options = () => this.request<Options>('GET', '/api/v1/deck/options')

  /** Trennt das Gerät auch im Spiel. Klappt das nicht, kann der Spieler es dort selbst tun. */
  leave = () => this.request<void>('DELETE', '/api/v1/deck/device').catch(() => undefined)

  async press(press: Press) {
    await this.request<void>('POST', '/api/v1/deck/press', press)
    // Das Spiel braucht einen Moment, dann meldet es den neuen Stand.
    this.pressedAt = Date.now()
    for (const delay of [500, 1200]) setTimeout(() => this.wake(), delay)
  }

  private async request<T>(method: string, path: string, body?: object, account = this.account): Promise<T> {
    let response: Response
    try {
      response = await fetch((account.address ?? HOME) + path, {
        method,
        // Einer Weiterleitung folgt das Plugin nicht, sonst ginge der Schlüssel an eine andere Adresse.
        redirect: 'error',
        headers: { ...(account.key ? { Authorization: `Bearer ${account.key}` } : {}), ...(body ? { 'Content-Type': 'application/json' } : {}) },
        body: body ? JSON.stringify(body) : undefined,
        signal: AbortSignal.timeout(TIMEOUT_MS),
      })
    } catch {
      throw new GameError('Das Spiel ist unter dieser Adresse nicht zu erreichen.', 0)
    }
    if (!response.ok) {
      const answer = (await response.json().catch(() => undefined)) as { message?: unknown } | undefined
      throw new GameError(typeof answer?.message === 'string' ? answer.message : `Das Spiel antwortet mit Fehler ${response.status}.`, response.status)
    }
    if (response.status === 204) return undefined as T
    return (await response.json().catch(() => {
      throw new GameError('Unter dieser Adresse läuft kein Leitstelle-Live.', 0)
    })) as T
  }
}
