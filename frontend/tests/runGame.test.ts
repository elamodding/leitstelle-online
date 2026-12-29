import { beforeEach, describe, expect, it, vi } from 'vitest'
import { advance, bestRun, DRONES_FROM, meters, newRun, RUNNER, saveRun, SHAPES, type Controls, type Run } from '@/lib/runGame'

const store = new Map<string, string>()
vi.stubGlobal('localStorage', { getItem: (key: string) => store.get(key) ?? null, setItem: (key: string, value: string) => store.set(key, value) })

const WIDTH = 640
/** Wiederholbarer Zufall. */
function dice(seed: number) {
  let a = seed
  return () => {
    a = (a * 16807) % 2147483647
    return a / 2147483647
  }
}
/** Spielt wie jemand, der rechtzeitig hinsieht. */
function decide(run: Run): Controls {
  const next = run.obstacles.find((o) => o.x + SHAPES[o.kind].width > RUNNER.x)
  if (!next) return { jump: false, duck: false }
  const seconds = (next.x - RUNNER.x - RUNNER.width) / run.speed
  if (next.lift > 20) return { jump: false, duck: seconds < 0.15 }
  return { jump: run.y > 0 ? run.rise > 0 : seconds < 0.12 && seconds > -0.05, duck: false }
}

describe('Einsatzlauf', () => {
  beforeEach(() => store.clear())

  it('endet am ersten Hindernis, wenn niemand springt', () => {
    const run = newRun()
    const random = dice(5)
    for (let i = 0; i < 60 * 20 && !run.over; i++) advance(run, { jump: false, duck: false }, 1 / 60, WIDTH, random)
    expect(run.over).toBe(true)
    expect(meters(run)).toBeLessThan(80)
  })

  it('ist immer zu schaffen, auch auf Höchsttempo und mit Drohnen', () => {
    for (let seed = 1; seed <= 12; seed++) {
      const run = newRun()
      const random = dice(seed * 97)
      for (let i = 0; i < 60 * 120 && !run.over; i++) advance(run, decide(run), 1 / 60, WIDTH, random)
      expect(run.over, `Lauf ${seed} endet nach ${meters(run)} m bei ${JSON.stringify(run.obstacles[0])}`).toBe(false)
      expect(meters(run)).toBeGreaterThan(DRONES_FROM * 4)
    }
  })

  it('springt nach kurzem Druck niedriger', () => {
    const top = (held: number) => {
      const run = newRun()
      let highest = 0
      for (let i = 0; i < 60; i++) {
        advance(run, { jump: i < held, duck: false }, 1 / 60, WIDTH, () => 0)
        highest = Math.max(highest, run.y)
      }
      return highest
    }
    expect(top(2)).toBeLessThan(top(30) * 0.7)
  })

  it('überspringt nach einem Ruckler kein Hindernis', () => {
    const run = { ...newRun(), obstacles: [{ kind: 'barrier' as const, x: RUNNER.x + 40, lift: 0 }], speed: 660 }
    advance(run, { jump: false, duck: false }, 5, WIDTH, () => 0)
    expect(run.over).toBe(true)
  })

  it('merkt sich nur eine größere Bestweite', () => {
    expect(saveRun(120)).toBe(true)
    expect(saveRun(80)).toBe(false)
    expect(bestRun()).toBe(120)
  })
})
