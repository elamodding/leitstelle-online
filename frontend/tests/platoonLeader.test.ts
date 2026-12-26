import { describe, expect, it } from 'vitest'
import { courseSeconds, WAITS } from '@/lib/courses'
import { isLed } from '@/lib/staff'
import type { Training, Vehicle, VehicleType } from '@/lib/types'

const type = (...roles: string[]) => ({ capabilities: { roles } }) as unknown as VehicleType
const vehicle = (leaders: number) => ({ trainings: leaders ? { zugfuehrer: leaders } : {} }) as unknown as Vehicle

describe('Zugführer', () => {
  it('führt nur von einem Einsatzleitwagen der Feuerwehr aus', () => {
    expect(isLed(vehicle(1), type('ELW1'))).toBe(true)
    expect(isLed(vehicle(1), type('ELW2', 'ELW1'))).toBe(true)
    expect(isLed(vehicle(0), type('ELW1'))).toBe(false)
    expect(isLed(vehicle(1), type('LF'))).toBe(false)
    expect(isLed(vehicle(1), undefined)).toBe(false)
  })
})

describe('Wartezeit der Schulen', () => {
  it('reicht von sofort bis zu einem Tag', () => {
    const minutes = WAITS.map((w) => w.minutes)
    expect(minutes[0]).toBe(0)
    expect(minutes.at(-1)).toBe(1440)
    expect([...minutes].sort((a, b) => a - b)).toEqual(minutes)
  })
  it('verlängert den Unterricht nicht über 12 Stunden', () => {
    expect(courseSeconds({ durationMinutes: 720 } as Training, 3, 1)).toBe(12 * 3600)
  })
})
