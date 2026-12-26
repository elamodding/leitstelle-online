import { ref } from 'vue'

/** Was sich an der Jahreszeit abschalten lässt, je Gerät. */
const stored = (key: string) => {
  const on = ref(localStorage.getItem(key) !== 'off')
  const set = (value: boolean) => {
    on.value = value
    localStorage.setItem(key, value ? 'on' : 'off')
  }
  return { on, set }
}
export const decoration = stored('christmasDecoration')
export const snow = stored('snow')

export interface Flake { x: number; y: number; size: number; speed: number; sway: number; phase: number }

/** So viele Flocken, dass man die Karte noch gut lesen kann. */
export const flakeCount = (width: number, height: number) => Math.round(Math.min(70, Math.max(18, (width * height) / 17_000)))

export function createFlake(width: number, height: number, random = Math.random): Flake {
  // Große Flocken sind näher und fallen schneller.
  const depth = random()
  return { x: random() * width, y: random() * height, size: 1.2 + depth * 2.6, speed: 18 + depth * 34, sway: 8 + random() * 18, phase: random() * Math.PI * 2 }
}

/** Lässt eine Flocke `seconds` weiterfallen. Unten verschwundene kommen oben wieder herein. */
export function fall(flake: Flake, seconds: number, width: number, height: number) {
  flake.phase += seconds * 0.8
  flake.y += flake.speed * seconds
  flake.x += Math.cos(flake.phase) * flake.sway * seconds
  if (flake.y > height + flake.size) flake.y = -flake.size
  if (flake.x < -flake.size) flake.x = width + flake.size
  else if (flake.x > width + flake.size) flake.x = -flake.size
}

export interface Rocket { x: number; y: number; drift: number; speed: number; top: number; color: string }
export interface Spark { x: number; y: number; vx: number; vy: number; life: number; color: string }

/** Eine Rakete steigt vom unteren Rand in die obere Hälfte. */
export function launch(width: number, height: number, colors: string[], random = Math.random): Rocket {
  return {
    x: width * (0.08 + random() * 0.84), y: height, drift: (random() - 0.5) * 60, speed: height * (0.5 + random() * 0.2),
    top: height * (0.12 + random() * 0.33), color: colors[Math.floor(random() * colors.length)] ?? '#ffd43b',
  }
}
/** @returns `false`, sobald sie oben ist und platzt */
export function rise(rocket: Rocket, seconds: number) {
  rocket.x += rocket.drift * seconds
  rocket.y -= rocket.speed * seconds
  return rocket.y > rocket.top
}
export function burst(rocket: Rocket, random = Math.random): Spark[] {
  const power = 120 + random() * 110
  return Array.from({ length: 60 }, (_, i) => {
    const angle = (i / 60) * Math.PI * 2
    const speed = power * [1, 0.8, 0.5][i % 3]!
    return { x: rocket.x, y: rocket.y, vx: Math.cos(angle) * speed, vy: Math.sin(angle) * speed, life: 1.2 + random() * 0.6, color: i % 5 ? rocket.color : '#fff3bf' }
  })
}
/** Ein Funke fliegt langsamer werdend weiter und sinkt. @returns `false`, sobald er verloschen ist */
export function glow(spark: Spark, seconds: number) {
  spark.life -= seconds
  const drag = Math.max(0, 1 - 1.3 * seconds)
  spark.vx *= drag
  spark.vy = spark.vy * drag + 42 * seconds
  spark.x += spark.vx * seconds
  spark.y += spark.vy * seconds
  return spark.life > 0
}
