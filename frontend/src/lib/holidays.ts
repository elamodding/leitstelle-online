import type { HolidayKey, HolidayPhase } from './types'

/** Was über die Seite fällt oder steigt. */
export type Falling = 'snow' | 'fireworks' | 'hearts' | 'petals' | 'confetti' | 'leaves'

interface Look {
  name: string
  /** Schnur der Girlande und ihre Lampen. */
  cord: string
  lights: [string, string]
  falling: Falling
  colors: string[]
  /** Figur zum Anklicken: eine, mehrere (im Akkusativ). */
  figure: [string, string]
}

const BRIGHT = ['#ff4d4d', '#ffd43b', '#69db7c', '#f783ac', '#ffa94d', '#f8f9fa']
export const LOOKS: Record<HolidayKey, Look> = {
  NEW_YEAR: { name: 'Silvester', cord: '#8a6d1f', lights: ['#ffd43b', '#fff3bf'], falling: 'fireworks', colors: ['#ffd43b', '#ff6b6b', '#8ce99a', '#f783ac', '#ffe8cc', '#ffa94d'], figure: ['eine Rakete', 'Raketen'] },
  CHRISTMAS: { name: 'Weihnachten', cord: '#1f5130', lights: ['#ff4d4d', '#ffd43b'], falling: 'snow', colors: [], figure: ['einen Weihnachtsmann', 'Weihnachtsmänner'] },
  EPIPHANY: { name: 'Heilige Drei Könige', cord: '#5c3d7a', lights: ['#ffd43b', '#fff3bf'], falling: 'snow', colors: [], figure: ['einen Stern', 'Sterne'] },
  NICHOLAS: { name: 'Nikolaus', cord: '#1f5130', lights: ['#ff4d4d', '#fff3d6'], falling: 'snow', colors: [], figure: ['einen Nikolausstiefel', 'Nikolausstiefel'] },
  EMERGENCY_DAY: { name: 'Tag des Notrufs', cord: '#8b1018', lights: ['#ff6b6b', '#f8f9fa'], falling: 'confetti', colors: ['#e3121b', '#f8f9fa', '#ff8787'], figure: ['ein Notruftelefon', 'Notruftelefone'] },
  VALENTINE: { name: 'Valentinstag', cord: '#7a1f3a', lights: ['#ff8fab', '#ffe3ec'], falling: 'hearts', colors: ['#ff6b8b', '#e64980', '#ffc2d1'], figure: ['ein Herz', 'Herzen'] },
  EASTER: { name: 'Ostern', cord: '#4c7a2e', lights: ['#ffe066', '#ffc9de'], falling: 'petals', colors: ['#ffdeeb', '#fff9db', '#ffc9de'], figure: ['ein Osterei', 'Ostereier'] },
  MAY: { name: 'Maifeiertag', cord: '#3f7d34', lights: ['#ffe066', '#ff8787'], falling: 'petals', colors: ['#d8f5a2', '#fff9db', '#ffdeeb'], figure: ['einen Maibaum', 'Maibäume'] },
  FATHERS_DAY: { name: 'Vatertag', cord: '#4c7a2e', lights: ['#ffa94d', '#d8f5a2'], falling: 'petals', colors: ['#d8f5a2', '#fff9db', '#ffe8cc'], figure: ['einen Bollerwagen', 'Bollerwagen'] },
  PENTECOST: { name: 'Pfingsten', cord: '#3f7d34', lights: ['#ff8fab', '#fff3d6'], falling: 'petals', colors: ['#ffc9de', '#ff8fab', '#fff0f6'], figure: ['eine Pfingstrose', 'Pfingstrosen'] },
  UNITY: { name: 'Tag der Deutschen Einheit', cord: '#3a3a3a', lights: ['#ff4d4d', '#ffd43b'], falling: 'confetti', colors: ['#212529', '#e3121b', '#ffd43b'], figure: ['einen Luftballon', 'Luftballons'] },
  HALLOWEEN: { name: 'Halloween', cord: '#3d3226', lights: ['#ff922b', '#ffd8a8'], falling: 'leaves', colors: ['#d9480f', '#e8890c', '#8a3c0a', '#b08900'], figure: ['einen Kürbis', 'Kürbisse'] },
  MARTIN: { name: 'St. Martin', cord: '#5a3a1a', lights: ['#ffd43b', '#ff922b'], falling: 'leaves', colors: ['#d9480f', '#e8890c', '#b08900', '#8a3c0a'], figure: ['eine Laterne', 'Laternen'] },
  CARNIVAL: { name: 'Karneval', cord: '#a61e4d', lights: ['#ffd43b', '#69db7c'], falling: 'confetti', colors: BRIGHT, figure: ['ein Bonbon', 'Bonbons'] },
  WINTER: { name: 'Winter', cord: '#6b747d', lights: ['#ffffff', '#dee2e6'], falling: 'snow', colors: [], figure: ['einen Schneemann', 'Schneemänner'] },
}

/** Der Abschnitt, der gerade gilt. Der Server schickt auch die nächsten mit, damit offene Seiten von selbst wechseln. */
export const currentPhase = (phases: HolidayPhase[] | undefined, now: number) =>
  phases?.find((p) => new Date(p.startsAt).getTime() <= now && now < new Date(p.endsAt).getTime())

/** Pause bis zur nächsten Figur in Millisekunden, etwas unregelmäßig. Der Server zählt nichts, was früher als nach 60 % kommt. */
export const nextFigure = (seconds: number, random = Math.random) => seconds * 1000 * (0.75 + random() * 0.5)

const CLOCK = new Intl.DateTimeFormat('de-DE', { day: 'numeric', month: 'long' })
/** „31. Dezember bis 2. Januar“ aus zwei Tagen wie 2026-12-31. */
export function spanText(start: string, end: string) {
  const [from, to] = [start, end].map((day) => CLOCK.format(new Date(`${day}T12:00:00`)))
  return from === to ? from! : `${from} bis ${to}`
}
