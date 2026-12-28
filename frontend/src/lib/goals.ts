import type { LessonKey } from './guide'
import type { PictureName } from './pictures'

export type GoalKey = 'slot' | 'vehicle' | 'staff' | 'station' | 'aao' | 'calls' | 'training' | 'alliance' | 'view'

/** Was die Ziele vom Spielstand wissen müssen. */
export interface GoalState {
  /** Fertige und im Ausbau befindliche Stellplätze aller eigenen Wachen. */
  slots: number
  vehicles: number
  stations: number
  /** Es läuft eine Werbung um neue Leute. */
  recruiting: boolean
  presets: number
  /** Der Spieler nimmt Notrufe selbst an. Fehlt, wenn es auf diesem Server keine gibt. */
  calls?: boolean
  alliance: boolean
  simple: boolean
  /** Erledigte Lektionen. */
  lessons: string[]
  /** Preise des nächsten Schritts, soweit bekannt. */
  prices: Partial<Record<GoalKey, number>>
}

/** Ein Ziel nach dem ersten Einsatz. Erreicht ist es, wenn es im Spiel wirklich geschafft wurde. */
export interface Goal {
  key: GoalKey
  title: string
  text: string
  picture: PictureName
  /** Diese Lektion zeigt den Weg im Spiel. */
  lesson?: LessonKey
  /** Sonst führt der Knopf in dieses Fenster. */
  open?: { kind: 'settings'; tab: 'play'; label: string }
  done: (state: GoalState) => boolean
}

export const GOALS: Goal[] = [
  { key: 'slot', title: 'Baue einen zweiten Stellplatz', text: 'Erst mit einem freien Stellplatz passt ein weiteres Fahrzeug in deine Wache.', picture: 'expand', lesson: 'expand', done: (s) => s.slots > 1 },
  { key: 'vehicle', title: 'Kaufe ein zweites Fahrzeug', text: 'Damit schaffst du zwei Einsätze zugleich, und es kommen neue Arten dazu.', picture: 'shop', lesson: 'buy', done: (s) => s.vehicles > 1 },
  { key: 'staff', title: 'Gewinne neue Leute', text: 'Jedes Fahrzeug braucht eine Besatzung. Eine Werbung bringt nach und nach neue Leute.', picture: 'staff', lesson: 'staff', done: (s) => s.recruiting },
  { key: 'station', title: 'Baue eine zweite Wache', text: 'Jede Wache bringt eigene Einsätze in ihrer Umgebung.', picture: 'grow', lesson: 'grow', done: (s) => s.stations > 1 },
  { key: 'aao', title: 'Lege eine Alarmvorlage an', text: 'Mit einer Vorlage wählst du deine Fahrzeuge auf einen Tastendruck aus.', picture: 'aao', lesson: 'aao', done: (s) => s.presets > 0 },
  { key: 'calls', title: 'Nimm Notrufe selbst an', text: 'Dann klingelt es, und du fragst den Anrufer aus. Einschalten kannst du das in den Einstellungen.', picture: 'calls', open: { kind: 'settings', tab: 'play', label: 'Einstellungen öffnen' }, done: (s) => s.calls !== false },
  { key: 'training', title: 'Lerne die Lehrgänge kennen', text: 'Fachkräfte öffnen dir besondere Fahrzeuge und größere Einsätze.', picture: 'training', lesson: 'training', done: (s) => s.lessons.includes('training') },
  { key: 'alliance', title: 'Tritt einem Verbund bei', text: 'Zusammen schafft ihr Großlagen, und andere helfen dir bei deinen Einsätzen.', picture: 'alliance', lesson: 'alliance', done: (s) => s.alliance },
  { key: 'view', title: 'Schalte alle Bereiche frei', text: 'Du kennst dich jetzt aus. In den Einstellungen stellst du auf die volle Ansicht um.', picture: 'map', open: { kind: 'settings', tab: 'play', label: 'Einstellungen öffnen' }, done: (s) => !s.simple },
]

/** Übersprungene Ziele stehen neben den Lektionen im Konto. */
export const skipKey = (key: GoalKey) => `skip${key}`
/** Geschafft bleibt geschafft, auch wenn die Werbung endet oder ein Fahrzeug verkauft wird. */
export const doneKey = (key: GoalKey) => `done${key}`

export interface GoalView extends Goal {
  reached: boolean
  skipped: boolean
  price?: number
}
export const goalList = (state: GoalState): GoalView[] => GOALS.map((g) => ({
  ...g, reached: g.done(state) || state.lessons.includes(doneKey(g.key)), skipped: state.lessons.includes(skipKey(g.key)), price: state.prices[g.key],
}))
export const nextGoal = (list: GoalView[]) => list.find((g) => !g.reached && !g.skipped)
