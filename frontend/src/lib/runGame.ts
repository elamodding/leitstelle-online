/** Regeln des Einsatzlaufs: Eine Feuerwehrkraft läuft, springt über Hindernisse und duckt sich unter Drohnen. Ohne Bild und Ton. */
export const HEIGHT = 220
/** Oberkante der Straße. */
export const GROUND = 182
export const RUNNER = { x: 46, width: 26, height: 50, ducked: 28 }
const GRAVITY = 2400
const JUMP = 780
/** Wer die Taste früh loslässt, springt niedriger. */
const SHORT = 330
const DIVE = 1500
const START_SPEED = 270
const TOP_SPEED = 660
const FASTER = 6.5
/** So viele Bildpunkte sind ein Meter. */
const METER = 25
/** Ab dieser Strecke kommen Drohnen. */
export const DRONES_FROM = 250
/** Nach so vielen Metern wechseln sich Tag und Nacht ab. */
export const DAY = 400

export type ObstacleKind = 'cone' | 'cones' | 'barrier' | 'hydrant' | 'drone'
/** @property lift Abstand der Unterkante vom Boden */
interface Shape { width: number; height: number; lift: number }
export const SHAPES: Record<ObstacleKind, Shape> = {
  cone: { width: 18, height: 26, lift: 0 },
  cones: { width: 44, height: 26, lift: 0 },
  barrier: { width: 30, height: 42, lift: 0 },
  hydrant: { width: 20, height: 34, lift: 0 },
  drone: { width: 40, height: 16, lift: 34 },
}
export interface Obstacle { kind: ObstacleKind; x: number; lift: number }
export interface Run {
  /** Höhe der Füße über dem Boden. */
  y: number
  rise: number
  ducked: boolean
  speed: number
  distance: number
  obstacles: Obstacle[]
  /** Bis zum nächsten Hindernis noch zu laufen. */
  gap: number
  over: boolean
}
export interface Controls { jump: boolean; duck: boolean }

export const newRun = (): Run => ({ y: 0, rise: 0, ducked: false, speed: START_SPEED, distance: 0, obstacles: [], gap: 500, over: false })
export const meters = (run: Run) => Math.floor(run.distance / METER)

/** So lange dauert ein voller Sprung. Zwei Hindernisse liegen immer weiter auseinander, sonst gäbe es kein Durchkommen. */
export const AIRTIME = (2 * JUMP) / GRAVITY
const REACTION = 0.4

function draw(run: Run, width: number, random: () => number): Obstacle {
  const kinds: ObstacleKind[] = ['cone', 'barrier', 'hydrant', 'cones']
  if (meters(run) >= DRONES_FROM) kinds.push('drone')
  const kind = kinds[Math.min(kinds.length - 1, Math.floor(random() * kinds.length))]!
  // Tief fliegende Drohnen muss man überspringen, unter hohen hindurchtauchen.
  return { kind, x: width, lift: kind === 'drone' && random() < 0.4 ? 8 : SHAPES[kind].lift }
}

/** Etwas kleiner als gezeichnet, damit nur echte Berührungen zählen. */
const SLACK = 4
function hits(run: Run, o: Obstacle): boolean {
  const { width, height } = SHAPES[o.kind]
  const tall = run.ducked ? RUNNER.ducked : RUNNER.height
  return o.x + SLACK < RUNNER.x + RUNNER.width - SLACK && o.x + width - SLACK > RUNNER.x + SLACK
    && run.y + SLACK < o.lift + height && run.y + tall - SLACK > o.lift
}

/** Schritte in Sekunden. Nach einem Ruckler zählt höchstens dieser, sonst liefe man durch Hindernisse hindurch. */
const LONGEST = 1 / 60
export function advance(run: Run, controls: Controls, seconds: number, width: number, random: () => number = Math.random) {
  for (let left = Math.min(seconds, 0.1); left > 0 && !run.over; left -= LONGEST) step(run, controls, Math.min(left, LONGEST), width, random)
}

function step(run: Run, controls: Controls, dt: number, width: number, random: () => number) {
  if (run.y === 0 && run.rise === 0 && controls.jump) run.rise = JUMP
  if (run.y > 0 || run.rise > 0) {
    if (!controls.jump && run.rise > SHORT) run.rise = SHORT
    run.rise -= (GRAVITY + (controls.duck ? DIVE * 2 : 0)) * dt
    run.y += run.rise * dt
    if (run.y <= 0) run.y = run.rise = 0
  }
  run.ducked = controls.duck && run.y === 0
  run.speed = Math.min(TOP_SPEED, run.speed + FASTER * dt)
  const way = run.speed * dt
  run.distance += way
  run.obstacles.forEach((o) => (o.x -= way))
  run.obstacles = run.obstacles.filter((o) => o.x > -60)
  run.gap -= way
  if (run.gap <= 0) {
    const next = draw(run, width, random)
    run.obstacles.push(next)
    run.gap = SHAPES[next.kind].width + run.speed * (AIRTIME + REACTION + random() * 0.9)
  }
  run.over = run.obstacles.some((o) => hits(run, o))
}

const KEY = 'll-run'
export function bestRun(): number {
  try {
    return Math.max(0, Math.floor(Number(localStorage.getItem(KEY)) || 0))
  } catch {
    return 0
  }
}
/** Merkt sich eine neue Bestweite auf diesem Gerät. */
export function saveRun(way: number): boolean {
  if (way <= bestRun()) return false
  try {
    localStorage.setItem(KEY, String(way))
  } catch { /* dann gilt sie nur bis zum Schließen */ }
  return true
}
