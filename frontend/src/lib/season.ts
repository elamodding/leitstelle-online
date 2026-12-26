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
