import { reactive } from 'vue'
import { api } from './api'
import type { TicketImage } from './types'

/** Sucht 20 Sekunden lang, woran ein Ruckeln liegt, während der Spieler ganz normal weiterspielt. */
export const TEST_S = 20
/** Ab so langen Pausen zwischen zwei Bildern stockt es sichtbar. */
const JERK_MS = 50
/** Kürzere Vorgänge des Browsers meldet er gar nicht erst. */
const CLICK_MS = 104
const PING_EVERY_MS = 3000

/** Was der Browser über ein Bild sagt, das zu lange gebraucht hat. Bisher nur in Chrome, Edge und Opera. */
export interface LongFrame {
  duration: number
  blockingDuration: number
  scripts: { duration: number; invoker: string; sourceURL: string; sourceFunctionName: string }[]
}
export interface Sample {
  /** Abstände zwischen den Bildern in Millisekunden. */
  gaps: number[]
  /** Fehlt, wenn der Browser sie nicht meldet. */
  frames?: LongFrame[]
  /** Längste Wartezeit nach einem Klick oder Tastendruck in Millisekunden. */
  click?: number
  /** Antwortzeiten des Servers in Millisekunden. */
  pings: number[]
  /** So viele Anfragen sind gescheitert. */
  lost?: number
}
/** `game`: Das Spiel rechnet zu lange. `browser`: Die Bilder kommen zu spät, obwohl das Spiel nicht rechnet. `network`: Der Server antwortet langsam. `unknown`: Der Browser verrät nicht, ob das Spiel rechnet. */
export type LagCause = 'game' | 'browser' | 'network' | 'unknown'
export interface LagReport {
  fps: number
  /** So schnell kamen die schnellsten Bilder. Läuft alles gleich langsam, zeigt der Bildschirm in Wirklichkeit mehr. */
  screen: number
  worst: number
  jerks: number
  /** Anteil der Zeit, in der das Spiel den Browser blockiert hat, in Prozent. */
  blocked?: number
  click?: number
  ping?: number
  slowestPing?: number
  lost: number
  /** Was am längsten gerechnet hat. */
  scripts: string[]
  causes: LagCause[]
}

const middle = (sorted: number[]) => sorted[sorted.length >> 1]
const at = (sorted: number[], share: number) => sorted[Math.floor((sorted.length - 1) * share)] ?? 0
const ascending = (values: number[]) => [...values].sort((a, b) => a - b)

/** Nur Datei und Funktion. Adressen können Persönliches enthalten. */
const nameOf = (s: LongFrame['scripts'][number]) => `${s.sourceFunctionName || s.invoker.replace(/https?:\S+/g, '')} (${s.sourceURL.split(/[?#]/)[0]!.split('/').pop() || 'unbekannt'})`.trim().slice(0, 60)

export function evaluate({ gaps, frames, click, pings, lost = 0 }: Sample): LagReport {
  const total = gaps.reduce((a, b) => a + b, 0)
  const sorted = ascending(gaps)
  const fps = total ? Math.round((gaps.length * 1000) / total) : 0
  const screen = Math.round(1000 / (at(sorted, 0.1) || 1000))
  const jerks = gaps.filter((g) => g > JERK_MS).length
  const blocked = frames && total ? Math.round((100 * frames.reduce((a, f) => a + f.blockingDuration, 0)) / total) : undefined
  const answers = ascending(pings)
  const ping = middle(answers)
  const slowestPing = answers.at(-1)
  const spent = new Map<string, number>()
  for (const s of frames?.flatMap((f) => f.scripts) ?? []) spent.set(nameOf(s), (spent.get(nameOf(s)) ?? 0) + s.duration)
  const scripts = [...spent].sort((a, b) => b[1] - a[1]).slice(0, 3).map(([name, ms]) => `${name} ${Math.round(ms)} ms`)
  const causes: LagCause[] = []
  // Ein Aussetzer in 20 Sekunden fällt nicht auf, etwa wenn gerade ein Fenster aufgeht.
  // Feste 30 Bilder sind meist der Energiesparmodus, ab 100 sieht man fehlende Bilder kaum.
  const worst = sorted.at(-1) ?? 0
  const jerky = jerks > 3 || worst > 500 || fps < 28 || fps < 40 && screen > 45 || fps < 100 && fps < screen * 0.7
  const hangs = frames?.filter((f) => f.blockingDuration > 0).length ?? 0
  if ((blocked ?? 0) >= 5 || jerky && hangs && hangs * 2 >= jerks) causes.push('game')
  else if (jerky) causes.push(frames ? 'browser' : 'unknown')
  // Rechnet das Spiel zu lange, wartet auch eine schnelle Antwort. Dann zählt nur, was meistens gilt.
  if (lost || (ping ?? 0) > 400 || (slowestPing ?? 0) > 2000 && !causes.includes('game')) causes.push('network')
  return { fps, screen, worst: Math.round(worst), jerks, blocked, click: click && Math.round(click), ping: ping && Math.round(ping), slowestPing: slowestPing && Math.round(slowestPing), lost, scripts, causes }
}

const ADVICE: Record<LagCause, string> = {
  game: 'Das Spiel rechnet auf deinem Gerät zu lange. Schick uns die Messung, dann suchen wir die Stelle. Läuft es in einem Inkognito-Fenster ohne Erweiterungen besser, liegt es an einer davon.',
  browser: 'Das Spiel selbst rechnet kaum, trotzdem kommen die Bilder zu spät. Oft liegt das am Browser: Prüfe, ob die Grafikbeschleunigung an ist, schalte Erweiterungen testweise ab und schließe andere Fenster mit Videos oder Spielen.',
  unknown: 'Es ruckelt, aber dieser Browser verrät nicht, woran es liegt. Miss am besten noch einmal mit Chrome oder Edge oder schick uns die Messung.',
  network: 'Der Server antwortet dir langsam oder gar nicht. Prüfe deine Verbindung, am besten einmal mit Kabel statt WLAN.',
}
export const adviceOn = (report: LagReport) => (report.causes.length ? report.causes.map((c) => ADVICE[c]).join(' ') : 'In dieser Zeit lief alles flüssig. Miss am besten genau dann, wenn es ruckelt.')

/** So steht es im Ticket. */
export function lagData(r: LagReport): Record<string, string> {
  const data: Record<string, string | undefined> = {
    'Messung: Bilder je Sekunde': `${r.fps}, die schnellsten kamen mit ${r.screen}`,
    'Messung: Aussetzer': `${r.jerks} in ${TEST_S} s, längster ${r.worst} ms`,
    'Messung: Spiel blockiert': r.blocked === undefined ? undefined : `${r.blocked} % der Zeit`,
    'Messung: Längste Reaktion': r.click ? `${r.click} ms` : undefined,
    'Messung: Antwort des Servers': r.ping ? `${r.ping} ms, längste ${r.slowestPing} ms${r.lost ? `, ${r.lost} gescheitert` : ''}` : undefined,
    'Messung: Rechnet am längsten': r.scripts.join(', ').slice(0, 200) || undefined,
  }
  return Object.fromEntries(Object.entries(data).filter((e): e is [string, string] => !!e[1]))
}

/** Für Hinweis, Einstellungen und Ticket derselbe Stand. */
export const lagTest = reactive<{ left: number; report?: LagReport; failed: boolean; shown: boolean; writing: boolean; /** Angefangenes Ticket, das auf die Messung wartet. */ draft?: Record<string, unknown>; /** Angefangene Antwort in einem Ticket, die auf die Messung wartet. */ reply?: { ticket: number; text: string; images: TicketImage[] }; /** Zeitpunkt der Messung. */ at?: number }>({ left: 0, failed: false, shown: false, writing: false })

const KEEP_MS = 3_600_000
/** So lange lässt sich eine Messung noch verschicken, auch wenn der Hinweis schon geschlossen ist. */
export const isFresh = ({ at }: { at?: number }, now = Date.now()) => at !== undefined && now - at < KEEP_MS

function observe(type: string, seen: (entries: PerformanceEntry[]) => void, options = {}): (() => void) | undefined {
  if (typeof PerformanceObserver === 'undefined' || !PerformanceObserver.supportedEntryTypes?.includes(type)) return undefined
  const observer = new PerformanceObserver((list) => seen(list.getEntries()))
  observer.observe({ type, ...options })
  return () => observer.disconnect()
}

export async function startLagTest() {
  if (lagTest.left) return
  Object.assign(lagTest, { left: TEST_S, report: undefined, failed: false, shown: true })
  const sample: Sample = { gaps: [], pings: [] }
  const frames: LongFrame[] = []
  let hidden = document.hidden
  const hide = () => (hidden ||= document.hidden)
  document.addEventListener('visibilitychange', hide)
  const stopFrames = observe('long-animation-frame', (entries) => frames.push(...entries as unknown as LongFrame[]))
  const stopClicks = observe('event', (entries) => { sample.click = Math.max(sample.click ?? 0, ...entries.map((e) => e.duration)) }, { durationThreshold: CLICK_MS })
  const start = performance.now()
  let last = 0
  let frame = requestAnimationFrame(function next(time) {
    if (last) sample.gaps.push(time - last)
    last = time
    frame = requestAnimationFrame(next)
  })
  const open = new Set<number>()
  let lost = 0
  const ping = async () => {
    const asked = performance.now()
    open.add(asked)
    try {
      await api.config()
      sample.pings.push(performance.now() - asked)
    } catch {
      lost++
    }
    open.delete(asked)
  }
  void ping()
  const pings = setInterval(ping, PING_EVERY_MS)
  await new Promise<void>((done) => {
    const clock = setInterval(() => {
      lagTest.left = Math.max(0, Math.ceil(TEST_S - (performance.now() - start) / 1000))
      if (lagTest.left && !hidden) return
      clearInterval(clock)
      done()
    }, 250)
  })
  clearInterval(pings)
  // Was noch keine Antwort hat, zählt mit der Zeit bis jetzt.
  const end = performance.now()
  for (const asked of open) sample.pings.push(end - asked)
  cancelAnimationFrame(frame)
  stopFrames?.()
  stopClicks?.()
  document.removeEventListener('visibilitychange', hide)
  lagTest.left = 0
  lagTest.failed = hidden || !sample.gaps.length
  if (!lagTest.failed) Object.assign(lagTest, { report: evaluate({ ...sample, lost, frames: stopFrames && frames }), at: Date.now() })
}
