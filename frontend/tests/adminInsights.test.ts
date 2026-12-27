import { describe, expect, it } from 'vitest'
import { change, chartCsv, csv, formatUnit, type Figure } from '@/admin/insights'

const figure = (value: number | undefined, before: number | undefined, unit: Figure['unit'] = 'NUMBER', trend: Figure['trend'] = 'GOOD'): Figure => ({ label: 'x', value, before, unit, trend })

describe('Kennzahlen', () => {
  it('vergleicht mit dem Zeitraum davor', () => {
    expect(change(figure(150, 100))).toEqual({ text: '50 %', tone: 'good', up: true })
    expect(change(figure(150, 100, 'NUMBER', 'BAD'))?.tone).toBe('bad')
    expect(change(figure(40, 50, 'PERCENT'))).toEqual({ text: '10 Punkte', tone: 'bad', up: false })
    expect(change(figure(5, 0))?.text).toBe('vorher keine')
    expect(change(figure(5, 5))).toMatchObject({ text: 'unverändert', tone: 'even' })
    expect(change(figure(5, undefined))).toBeUndefined()
  })
  it('schreibt Einheiten aus', () => {
    expect(formatUnit(null, 'NUMBER')).toBe('–')
    expect(formatUnit(12.34, 'PERCENT')).toBe('12,3 %')
    expect(formatUnit(1200, 'MINUTES')).toBe('20 Std.')
    expect(formatUnit(0, 'SECONDS')).toBe('0 Sek.')
  })
})

describe('CSV', () => {
  it('schützt Trennzeichen und Formeln aus Texten', () => {
    expect(csv(['a', 'b'], [['=1+1', 2.5], ['x;"y"', null]])).toBe('\uFEFFa;b\r\n\'=1+1;2,5\r\n"x;""y""";')
  })
  it('stellt Wochentage als Zeilen dar', () => {
    const text = chartCsv({ title: 't', kind: 'GRID', unit: 'NUMBER', labels: ['0', '1'], names: [], series: [{ name: 'Montag', values: [1, null] }] })
    expect(text).toBe('\uFEFFWochentag;0 Uhr;1 Uhr\r\nMontag;1;')
  })
})
