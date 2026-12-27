import { describe, expect, it } from 'vitest'
import * as ranks from '../src/lib/ranks'

const list = [
  { id: 4, name: 'Neuling', icon: '🌱', color: '#81C784', points: 0, reward: 0, discord: true },
  { id: 2, name: 'Praktikant', icon: '📎', color: '#9CCC65', points: 2500, reward: 1000, discord: true },
  { id: 9, name: 'Funkschüler', icon: '📻', color: '#C0CA33', points: 7500, reward: 2000, discord: true },
]

describe('Ränge', () => {
  it('findet den Rang genau ab der Schwelle', () => {
    expect(ranks.rankAt(list, 0)?.id).toBe(4)
    expect(ranks.rankAt(list, 2499)?.id).toBe(4)
    expect(ranks.rankAt(list, 2500)?.id).toBe(2)
    expect(ranks.rankAt(list, 9e9)?.id).toBe(9)
    expect(ranks.rankAt([], 5)).toBeUndefined()
  })

  it('kennt den nächsten Rang und den Weg dorthin', () => {
    expect(ranks.nextRank(list, 2500)?.id).toBe(9)
    expect(ranks.nextRank(list, 7500)).toBeUndefined()
    expect(ranks.rankProgress(list, 5000)).toBeCloseTo(0.5)
    expect(ranks.rankProgress(list, 7500)).toBe(1)
  })

  it('wählt lesbare Schrift zur Farbe', () => {
    expect(ranks.inkOn('#FFFFFF')).not.toBe(ranks.inkOn('#000000'))
  })
})
