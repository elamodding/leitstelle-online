import { compact, type Face } from './face.ts'
import { FLEET, FMS, ORGS, WINDOWS, type GameState, type KeySettings, type Link } from './model.ts'

export interface Press {
  action: string
  value?: string
}
interface Key {
  /** So sieht die Taste im verbundenen Zustand aus. */
  face(state: GameState, settings: KeySettings): Face
  /** Leer heißt: Hier fehlt noch eine Einstellung. */
  press(settings: KeySettings): Press | undefined
  /** Name und Symbol, solange es keinen Stand gibt. */
  label: string
  icon: string
}

const plural = (count: number, one: string, many: string) => `${count} ${count === 1 ? one : many}`
/** Diese Tasten bedienen nur das offene Einsatzfenster. */
const inMission = (state: GameState) => ({ dim: !state.view?.mission })

export const KEYS: Record<string, Key> = {
  missions: {
    label: 'Einsätze', icon: 'mission',
    face: ({ view }) => view
      ? { label: 'Einsätze', icon: 'mission', big: String(view.open), line: view.lacking ? `${view.lacking} unversorgt` : 'alles versorgt', color: view.lacking ? undefined : '#2f9e44' }
      : { label: 'Einsätze', icon: 'mission', line: 'Spiel öffnen', dim: true },
    press: () => ({ action: 'mission.open' }),
  },
  call: {
    label: 'Notruf', icon: 'phone',
    face: ({ calls }) => calls ? { label: 'Notruf 112', icon: 'phone', big: String(calls), line: 'Annehmen', alarm: true, blink: true } : { label: 'Notruf 112', icon: 'phone', line: 'ruhig', dim: true },
    press: () => ({ action: 'call.answer' }),
  },
  crew: {
    label: 'Einzelruf', icon: 'phone',
    face: ({ crewCall }) => crewCall ? { label: 'Einzelruf', icon: 'phone', line: 'Annehmen', alarm: true, blink: true } : { label: 'Einzelruf', icon: 'phone', line: 'ruhig', dim: true },
    press: () => ({ action: 'crew.answer' }),
  },
  radio: {
    label: 'Sprechwunsch', icon: 'radio',
    face: ({ requests }, { mode }) => requests
      ? { label: requests === 1 ? 'Sprechwunsch' : 'Sprechwünsche', icon: 'radio', big: String(requests), line: mode === 'nearest' ? 'Nächstes Ziel' : 'Annehmen', alarm: true }
      : { label: 'Sprechwunsch', icon: 'radio', line: 'keiner', dim: true },
    press: ({ mode }) => ({ action: mode === 'nearest' ? 'radio.nearest' : 'radio.open' }),
  },
  suitable: {
    label: 'Auswählen', icon: 'choose',
    face: (state) => ({
      label: 'Passende', icon: 'choose', ...inMission(state),
      line: !state.view?.mission ? 'kein Einsatz' : state.view.selected ? `${state.view.selected} gewählt` : 'auswählen',
    }),
    press: () => ({ action: 'mission.suitable' }),
  },
  preset: {
    label: 'AAO', icon: 'list',
    face: (state, { preset, presetName, presetColor }) => preset
      ? { label: 'AAO', text: presetName ?? '', line: state.view?.mission ? undefined : 'kein Einsatz', color: presetColor && /^#[0-9a-f]{6}$/i.test(presetColor) ? presetColor : undefined, ...inMission(state) }
      : { label: 'AAO', icon: 'list', line: 'Vorlage wählen', dim: true },
    press: ({ preset }) => (preset ? { action: 'mission.preset', value: preset } : undefined),
  },
  alarm: {
    label: 'Alarmieren', icon: 'alarm',
    face: ({ view }, { mode }) => {
      const label = mode === 'next' ? 'Alarm + weiter' : 'Alarmieren'
      if (!view?.mission) return { label, icon: 'alarm', line: 'kein Einsatz', dim: true }
      if (!view.selected) return { label, icon: 'alarm', line: 'nichts gewählt', dim: true }
      return { label, icon: 'alarm', big: String(view.selected), line: view.missing ? `${view.missing} fehlt noch` : 'vollständig', alarm: true }
    },
    press: ({ mode }) => ({ action: mode === 'next' ? 'mission.alarmNext' : 'mission.alarm' }),
  },
  browse: {
    label: 'Blättern', icon: 'right',
    face: ({ view }, { mode }) => ({ label: 'Einsatz', icon: mode === 'previous' ? 'left' : 'right', line: mode === 'previous' ? 'voriger' : 'nächster', dim: !view?.open }),
    press: ({ mode }) => ({ action: mode === 'previous' ? 'mission.previous' : 'mission.next' }),
  },
  mission: {
    label: 'Einsatz', icon: 'map',
    face: (state, { mode }) => ({
      label: 'Einsatz', ...inMission(state),
      ...(mode === 'share' ? { icon: 'share', line: 'freigeben' } : mode === 'recall' ? { icon: 'home', line: 'Übrige heim' } : { icon: 'map', line: 'auf der Karte' }),
    }),
    press: ({ mode }) => ({ action: mode === 'share' ? 'mission.share' : mode === 'recall' ? 'mission.recall' : 'mission.show' }),
  },
  vehicle: {
    label: 'Fahrzeug', icon: 'vehicle',
    face: ({ vehicles }, { vehicle, vehicleName }) => {
      if (!vehicle) return { label: 'Fahrzeug', icon: 'vehicle', line: 'Fahrzeug wählen', dim: true }
      const found = vehicles.find((v) => String(v.id) === vehicle)
      if (!found) return { label: 'Fahrzeug', text: vehicleName ?? '', line: 'nicht gefunden', dim: true }
      return { label: found.type, big: String(found.status), line: found.callsign, color: FMS[found.status], alarm: found.status === 5 }
    },
    press: ({ mode, vehicle }) => (vehicle ? { action: mode === 'show' ? 'vehicle.show' : 'vehicle.open', value: vehicle } : undefined),
  },
  fleet: {
    label: 'Fahrzeuge', icon: 'vehicle',
    face: ({ fms }, { org, status }) => {
      const group = FLEET[status ?? 'free'] ?? FLEET.free!
      const orgs = org && ORGS[org] ? [org] : Object.keys(fms)
      const count = orgs.reduce((sum, o) => sum + group.status.reduce((s, n) => s + (fms[o]?.[n] ?? 0), 0), 0)
      return { label: org && ORGS[org] ? ORGS[org] : 'Fahrzeuge', icon: 'vehicle', big: String(count), line: group.label, color: group.color }
    },
    press: () => ({ action: 'window.open', value: 'staffing' }),
  },
  credits: {
    label: 'Credits', icon: 'coins',
    face: ({ credits }) => ({ label: 'Credits', text: compact(credits), color: '#2f9e44' }),
    press: () => ({ action: 'window.open', value: 'statistics' }),
  },
  window: {
    label: 'Fenster', icon: 'list',
    face: ({ browser, mail }, { window }) => {
      const found = WINDOWS[window ?? '']
      if (!found) return { label: 'Fenster', icon: 'list', line: 'Fenster wählen', dim: true }
      return { label: found.label, icon: found.icon, line: window === 'inbox' && mail ? plural(mail, 'neue Nachricht', 'neue') : 'öffnen', alarm: window === 'inbox' && mail > 0, dim: !browser }
    },
    press: ({ window }) => (window && WINDOWS[window] ? { action: 'window.open', value: window } : undefined),
  },
  mute: {
    label: 'Ton', icon: 'sound',
    face: ({ view }) => view?.muted ? { label: 'Ton', icon: 'mute', line: 'stumm' } : { label: 'Ton', icon: 'sound', line: view ? `${view.volume} %` : 'Spiel öffnen', color: '#2f9e44', dim: !view },
    press: () => ({ action: 'sound.mute' }),
  },
  zoom: {
    label: 'Karte', icon: 'plus',
    face: ({ browser }, { mode }) => ({ label: 'Karte', icon: mode === 'out' ? 'minus' : 'plus', line: mode === 'out' ? 'weiter weg' : 'näher', dim: !browser }),
    press: ({ mode }) => ({ action: 'map.zoom', value: mode === 'out' ? '-1' : '1' }),
  },
}

/** Was auf einer Taste steht, auch ohne Verbindung. */
export function faceOf(name: string, link: Link, settings: KeySettings): Face {
  const key = KEYS[name]!
  if (link.kind === 'ready') return key.face(link.state, settings)
  const line = link.kind === 'new' ? 'Verbinden' : link.kind === 'ended' ? 'Neu verbinden' : link.kind === 'waiting' ? 'Moment …' : link.text
  return { label: key.label, icon: link.kind === 'new' || link.kind === 'ended' ? 'link' : key.icon, line, dim: link.kind !== 'new' && link.kind !== 'ended' }
}

/**
 * Kann die Taste gerade etwas auslösen? Sonst zeigt das Gerät gleich ein Warndreieck.
 * {@code fresh}: Kurz nach einem Druck ist der Stand noch der alte, dann entscheidet das Spiel.
 */
export function pressable(press: Press | undefined, link: Link, fresh = false): press is Press {
  if (!press || link.kind !== 'ready' || !link.state.browser) return false
  return fresh || !/^mission\.(suitable|preset|alarm|alarmNext|share|recall|show)$/.test(press.action) || !!link.state.view?.mission
}

export interface DialFace {
  title: string
  value: string
  indicator: number
  icon: string
}
interface Dial {
  /** Mehrere Rasten zusammen. */
  rotate(ticks: number): Press
  push: Press
  face(state: GameState): DialFace
  label: string
  icon: string
}
export const DIALS: Record<string, Dial> = {
  volumeDial: {
    label: 'Lautstärke', icon: 'sound',
    rotate: (ticks) => ({ action: 'sound.step', value: String(ticks * 5) }),
    push: { action: 'sound.mute' },
    face: ({ view }) => ({ title: 'Lautstärke', value: view ? (view.muted ? 'stumm' : `${view.volume} %`) : 'Spiel zu', indicator: Math.round(((view?.volume ?? 0) / 150) * 100), icon: view?.muted ? 'mute' : 'sound' }),
  },
  zoomDial: {
    label: 'Karte zoomen', icon: 'map',
    rotate: (ticks) => ({ action: 'map.zoom', value: String(Math.max(-4, Math.min(4, ticks))) }),
    push: { action: 'mission.show' },
    face: ({ browser }) => ({ title: 'Karte', value: browser ? 'Zoom' : 'Spiel zu', indicator: 50, icon: 'map' }),
  },
  browseDial: {
    label: 'Einsätze', icon: 'mission',
    rotate: (ticks) => ({ action: ticks > 0 ? 'mission.next' : 'mission.previous' }),
    push: { action: 'mission.open' },
    face: ({ view }) => ({ title: view?.keyword ?? 'Einsätze', value: view ? `${view.lacking} / ${view.open}` : 'Spiel zu', indicator: view?.open ? Math.round((view.lacking / view.open) * 100) : 0, icon: 'mission' }),
  },
}
export function dialOf(name: string, link: Link): DialFace {
  const dial = DIALS[name]!
  if (link.kind === 'ready') return dial.face(link.state)
  return { title: dial.label, value: link.kind === 'new' ? 'verbinden' : link.kind === 'ended' ? 'neu verb.' : link.kind === 'waiting' ? '…' : 'offline', indicator: 0, icon: dial.icon }
}
