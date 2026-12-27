import { describe, expect, it } from 'vitest'
import { topSpeed } from '../src/lib/speed'

const limits = { speedCar: 150, speedVan: 130, speedTruck: 100, speedHeavy: 90 }

describe('Höchsttempo', () => {
  it('richtet sich nach der Größe, nach eigenen Angaben und nach Umrüstungen', () => {
    expect(topSpeed({ icon: 'car', capabilities: { roles: [] } }, limits)).toBe(150)
    expect(topSpeed({ icon: 'truck', capabilities: { roles: [] } }, limits)).toBe(100)
    expect(topSpeed({ icon: 'command', capabilities: { roles: [], topSpeed: 100 } }, limits)).toBe(100)
    expect(topSpeed({ icon: 'ladder', capabilities: { roles: [], tuned: 10 } }, limits)).toBe(99)
    expect(topSpeed({ icon: 'helicopter', capabilities: { roles: [], speedKmh: 220 } }, limits)).toBe(220)
  })
})
