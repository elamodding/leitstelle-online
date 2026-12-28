import { describe, expect, it } from 'vitest'
import { listPath, parse } from '@/wiki/router'

describe('Adressen im Wiki', () => {
  it('erkennt Liste, Seite und Suche', () => {
    expect(parse('/', '')).toEqual({ name: 'home' })
    expect(parse('/fahrzeuge', '?org=fire&art=DLK&fremd=1')).toEqual({ name: 'list', section: 'fahrzeuge', filter: { org: 'fire', art: 'DLK' } })
    expect(parse('/einsaetze/brand', '')).toEqual({ name: 'page', section: 'einsaetze', key: 'brand' })
    expect(parse('/suche', '?q=LF%2020')).toEqual({ name: 'search', q: 'LF 20' })
    expect(parse('/quatsch', '')).toEqual({ name: 'missing' })
    expect(parse('/fahrzeuge/a/b', '')).toEqual({ name: 'missing' })
  })
  it('baut Adressen, die wieder dieselbe Liste ergeben', () => {
    expect(listPath('fahrzeuge', { org: '', q: undefined })).toBe('/fahrzeuge')
    expect(listPath('einsaetze', { gruppe: '' })).toBe('/einsaetze?gruppe=')
    const filter = { org: 'thw', gruppe: 'Räumen & Bergen', sort: '1', ab: 'true', seite: '2' }
    const [path, query] = listPath('einsaetze', filter).split('?')
    expect(parse(path!, `?${query}`)).toEqual({ name: 'list', section: 'einsaetze', filter })
  })
})
