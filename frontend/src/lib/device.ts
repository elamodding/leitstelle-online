import { reactive } from 'vue'
import { api, ApiError } from './api'
import { chosenQuality, measure, testing, type Quality } from './quality'

/** Technische Daten eines Geräts. Gelesen und gesendet wird nur, was der Spieler erlaubt hat. */
export interface DeviceReport {
  kind: 'COMPUTER' | 'TABLET' | 'PHONE'
  system: string
  browser: string
  gpu?: string
  cores?: number
  memoryGb?: number
  width: number
  height: number
  ratio: number
  quality: Quality
  fps?: number
}
export interface StoredDevice { id: string; device: DeviceReport; seenAt: string }
export interface DeviceState {
  available: boolean
  /** Fehlt, solange der Spieler nicht geantwortet hat. */
  allowed?: boolean
  /** Der Spieler weiß, dass das Team die Geräte bei seinem Konto sieht. */
  personal: boolean
  devices: StoredDevice[]
}
/** Dazu, was das Team über die Frage weiß. */
export interface TeamDeviceState extends DeviceState {
  /** Das Team hat noch einmal gefragt, der Spieler hat es noch nicht gesehen. */
  requestedAt?: string
  /** Zuletzt gezeigt und seitdem nicht beantwortet. */
  askedAt?: string
  answeredAt?: string
}

export const KIND_NAMES: Record<DeviceReport['kind'], string> = { COMPUTER: 'Computer', TABLET: 'Tablet', PHONE: 'Handy' }

const SOFTWARE = 'Ohne Grafikkarte (Software)'
/** Macht aus dem, was der Browser zur Grafikkarte sagt, einen lesbaren Namen: „ANGLE (NVIDIA, NVIDIA GeForce RTX 3060 (0x2504) Direct3D11 …)“ wird „NVIDIA GeForce RTX 3060“. */
export function gpuName(raw: string | null | undefined): string | undefined {
  let name = (raw ?? '').replace(/[\p{Cc}\s]+/gu, ' ').trim()
  if (!name) return undefined
  if (/swiftshader|llvmpipe|softpipe|basic render|software/i.test(name)) return SOFTWARE
  const angle = /^ANGLE \((.*)\)$/.exec(name)
  if (angle) {
    const parts = angle[1]!.split(', ')
    name = (parts.length > 1 ? parts[1] : parts[0])!
  }
  name = name
    .replace(/^ANGLE Metal Renderer: /, '')
    .replace(/^Vulkan [\d.]+ \((.*)\)$/, '$1')
    .replace(/ Direct3D.*$/, '')
    .replace(/\/PCIe.*$/i, '')
    .replace(/ OpenGL Engine$/, '')
    .replace(/^Mesa /, '')
    .replace(/, or similar$/, '')
    .replace(/\((?:R|TM|0x[0-9a-f]+)\)/gi, ' ')
    .replace(/\s+/g, ' ')
    .replace(/^(\S+) \1 /, '$1 ')
    .trim()
  return name.slice(0, 80) || undefined
}

export function systemOf(agent: string, touchPoints: number): string {
  if (/Android/.test(agent)) return 'Android'
  if (/iPhone|iPod/.test(agent)) return 'iOS'
  // Ein iPad gibt sich als Mac aus, nur hat ein Mac keinen Touchscreen.
  if (/iPad/.test(agent) || (/Macintosh/.test(agent) && touchPoints > 1)) return 'iPadOS'
  if (/Windows/.test(agent)) return 'Windows'
  if (/Macintosh/.test(agent)) return 'macOS'
  if (/CrOS/.test(agent)) return 'ChromeOS'
  return /Linux/.test(agent) ? 'Linux' : 'Anderes'
}

export function kindOf(agent: string, system: string): DeviceReport['kind'] {
  if (system === 'iPadOS' || (system === 'Android' && !/Mobile/.test(agent))) return 'TABLET'
  return system === 'iOS' || system === 'Android' ? 'PHONE' : 'COMPUTER'
}

/** Die Reihenfolge zählt: Fast jeder Browser nennt sich zusätzlich Chrome oder Safari. */
const BROWSERS: [RegExp, string][] = [
  [/(?:Edg|EdgA|EdgiOS)\/(\d+)/, 'Edge'], [/(?:OPR|OPT)\/(\d+)/, 'Opera'], [/SamsungBrowser\/(\d+)/, 'Samsung Internet'], [/(?:Firefox|FxiOS)\/(\d+)/, 'Firefox'],
  [/(?:Chrome|CriOS)\/(\d+)/, 'Chrome'], [/Version\/(\d+).*Safari/, 'Safari'],
]
export function browserOf(agent: string): string {
  for (const [pattern, name] of BROWSERS) {
    const found = pattern.exec(agent)
    if (found) return `${name} ${found[1]}`
  }
  return 'Anderer'
}

function gpu(): string | undefined {
  const context = document.createElement('canvas').getContext('webgl')
  if (!context) return SOFTWARE
  try {
    const info = context.getExtension('WEBGL_debug_renderer_info')
    return gpuName(context.getParameter(info ? info.UNMASKED_RENDERER_WEBGL : context.RENDERER) as string)
  } finally {
    // Browser erlauben nur wenige davon zugleich, die Karte in 3D braucht auch eine.
    context.getExtension('WEBGL_lose_context')?.loseContext()
  }
}

function collect(fps?: number): DeviceReport {
  const agent = navigator.userAgent
  const system = systemOf(agent, navigator.maxTouchPoints)
  // Im Hochformat gehaltene Handys zählten sonst doppelt.
  const [long, short] = [Math.max(screen.width, screen.height), Math.min(screen.width, screen.height)]
  return {
    kind: kindOf(agent, system), system, browser: browserOf(agent), gpu: gpu(), cores: navigator.hardwareConcurrency || undefined,
    memoryGb: (navigator as { deviceMemory?: number }).deviceMemory, width: Math.max(1, Math.round(long)), height: Math.max(1, Math.round(short)),
    ratio: Math.round(devicePixelRatio * 100) / 100, quality: chosenQuality.value, fps,
  }
}

/** Die Nummer entsteht erst mit der Erlaubnis und verschwindet mit ihr. Jedes Konto hat eine eigene, sonst ließen sich zwei Konten im selben Browser darüber verbinden. */
const store = (account: number) => `deviceId.${account}`
const forget = (account: number) => localStorage.removeItem(store(account))
function deviceId(account: number): string {
  let id = localStorage.getItem(store(account))
  if (!id) {
    // `randomUUID` gibt es nur über HTTPS.
    id = '10000000-1000-4000-8000-100000000000'.replace(/[018]/g, (c) => (Number(c) ^ (crypto.getRandomValues(new Uint8Array(1))[0]! & (15 >> (Number(c) / 4)))).toString(16))
    localStorage.setItem(store(account), id)
  }
  return id
}

/** Für Frage und Einstellungen derselbe Stand. */
export const deviceData = reactive<{ state?: DeviceState }>({})

async function send(account: number, fps?: number) {
  try {
    await api.reportDevice(deviceId(account), collect(fps))
  } catch (e) {
    // Gerade erst anderswo zurückgenommen, dann darf auch hier nichts liegen bleiben.
    if (e instanceof ApiError && e.status === 409) forget(account)
    throw e
  }
}

export async function loadDevices(account: number) {
  deviceData.state = await api.deviceData()
  // Auf einem anderen Gerät zurückgenommen, dann gilt das auch hier.
  if (!deviceData.state.allowed) forget(account)
  return deviceData.state
}

/** Antwort auf die Frage oder den Schalter. Mit der Erlaubnis geht das erste Mal gleich etwas hinaus, die Messung folgt später. */
export async function allowDevice(account: number, allowed: boolean) {
  deviceData.state = await api.allowDeviceData(allowed)
  if (!allowed) return forget(account)
  try {
    await send(account)
    deviceData.state = await api.deviceData()
  } catch {
    // Die Erlaubnis steht, gesendet wird beim nächsten Start wieder.
  }
}

const LATER_MS = 30_000
const SAMPLE_MS = 5000
const TRIES = 4
/** Misst einmal je Besuch, wenn das Spiel fertig geladen ist, und meldet das Gerät, falls es erlaubt ist. `current` nennt das Konto. Gibt eine Funktion zum Aufhören zurück. */
export function reportLater(current: () => number | undefined): () => void {
  let tries = 0
  let over = false
  let timer = setTimeout(report, LATER_MS)
  async function report() {
    try {
      const account = current()
      if (!account) return
      if (!tries++) await loadDevices(account)
      if (over || !deviceData.state?.available) return
      if (deviceData.state.allowed) {
        const speed = testing.value ? undefined : await measure(SAMPLE_MS)
        if (over) return
        if (speed || tries >= TRIES) {
          // Inzwischen kann der Spieler die Erlaubnis zurückgenommen haben, auch auf einem anderen Gerät.
          await loadDevices(account)
          if (over || !deviceData.state.allowed) return
          return await send(account, speed && Math.min(1000, Math.round(speed.fps)))
        }
      }
    } catch {
      return // Nebensache, beim nächsten Besuch klappt es wieder.
    }
    if (!over && tries < TRIES) timer = setTimeout(report, LATER_MS)
  }
  return () => {
    over = true
    clearTimeout(timer)
  }
}
