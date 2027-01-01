import { describe, expect, it, vi } from 'vitest'
import { looksOf, mergePacks } from '@/lib/graphics'
import { RIDE_ZOOM, rigOf, type RigParts, vehicleScaleAt } from '@/lib/rig'
import type { EquipmentLook, Picture } from '@/lib/types'

const picture = (image: string, more: Partial<Picture> = {}): Picture => ({ image, ratio: 0.5, right: true, size: 1, cycle: 1000, lights: [], ...more })
const gear = (more: Partial<EquipmentLook>): EquipmentLook => ({ shift: 0, sideShift: 0, lift: 0, aside: 0, ...more })
const truck = (more: Partial<RigParts>) => rigOf({ icon: 'swap', org: 'fire', ...more })

describe('Gespann aus dem Grafikpack', () => {
  it('nennt die Ansicht, die an diesem Fahrzeug fehlt', () => {
    const above = gear({ top: picture('oben') })
    const beside = gear({ side: picture('seite') })
    const upright = { look: { side: picture('wlf') } }
    expect(truck({ container: { key: 'ab', look: above } }).missing).toBeUndefined()
    expect(truck({ container: { key: 'ab', look: beside } }).missing).toBe('top')
    expect(truck({ ...upright, container: { key: 'ab', look: above } }).missing).toBe('side')
    expect(truck({ ...upright, trailer: { key: 'a', look: above } }).missing).toBe('side')
    expect(truck({ trailer: { key: 'a', look: beside } }).missing).toBeUndefined()
    expect(truck({ icon: 'img:1', container: { key: 'ab', look: beside } }).missing).toBe('fit')
    expect(truck({ container: { key: 'ab' } }).missing).toBeUndefined()
  })

  it('zeigt an Luftfahrzeugen kein Blaulicht, sondern Rot, Grün und einen Blitz', () => {
    // Für das Blinken legt das Spiel Regeln im Kopf der Seite an, hier gibt es keine Seite.
    vi.stubGlobal('document', { createElement: () => ({}), head: { appendChild: () => ({ sheet: { insertRule: () => 0 } }) } })
    const light = (color: string, when?: 'ALWAYS') => ({ x: 0.5, y: 0.5, size: 0.1, shape: 'ROUND' as const, color, pattern: '10', when })
    const heli = (...lights: ReturnType<typeof light>[]) => rigOf({ icon: 'helicopter', org: 'ems', air: true, look: { top: picture('rth', { lights }) } }).html
    expect(heli(light('#1e6bff'))).not.toContain('#1e6bff')
    expect(heli(light('#1e6bff')).match(/air-light/g)).toHaveLength(3)
    expect(heli(light('#1e6bff'), light('#ff2a1f'))).toContain('#ff2a1f')
    expect(heli(light('#1e6bff', 'ALWAYS'))).not.toContain('air-light')
    expect(truck({ look: { top: picture('hlf', { lights: [light('#1e6bff')] }) } }).html).toContain('#1e6bff')
    vi.unstubAllGlobals()
  })

  it('zeichnet ohne Pack die mitgelieferten Bilder', () => {
    const rig = truck({ trailer: { key: 'anh-x' }, container: { key: 'ab-x' } })
    expect(rig).toMatchObject({ hitch: 11.5, middle: 13, axle: 16, loads: true, upright: false })
    expect(rig.html).not.toContain('rig-part')
  })

  it('setzt die Mitte des Anhängers nach der Länge seines Bildes und dem Abstand', () => {
    const top = picture('anh', { ratio: 2 })
    expect(truck({ trailer: { key: 'a', look: gear({ top }) } }).middle).toBe(13)
    const rig = truck({ trailer: { key: 'a', look: gear({ top: { ...top, size: 2 }, shift: 4 }) } })
    expect(rig.middle).toBe(30)
    expect(rig.axle).toBe(33)
    expect(rig.sideTrailer).toBeUndefined()
  })

  it('hängt ein Bild von der Seite fest hinter ein Fahrzeug von der Seite', () => {
    const look = { side: picture('zug') }
    const both = gear({ side: picture('seite', { right: false }), top: picture('oben'), sideShift: 2, lift: 3 })
    const rig = truck({ look, trailer: { key: 'a', look: both } })
    expect(rig.sideTrailer).toEqual({ right: false, behind: { x: 22 + 17 + 2, y: (22 - 17) / 2 - 3 } })
    expect(rig.html).toContain('seite')
    // Hinter einem Fahrzeug von oben zählt das Bild von oben.
    expect(truck({ trailer: { key: 'a', look: both } }).html).toContain('oben')
  })

  it('rechnet gestreckte und gedrehte Bilder in den Platz ein', () => {
    const tune = { stretch: 1, turn: 0, bright: 1, contrast: 1, saturation: 1, hue: 0 }
    const top = (more: object) => gear({ top: picture('anh', { ratio: 2, tune: { ...tune, ...more } }) })
    expect(truck({ trailer: { key: 'a', look: top({ stretch: 2 }) } }).middle).toBe(26)
    expect(truck({ trailer: { key: 'a', look: top({ turn: 90 }) } }).middle).toBeCloseTo(6.5)
    const html = truck({ container: { key: 'ab', look: { ...top({ turn: 90 }), aside: 3 } } }).html
    expect(html).toContain('rotate:90deg')
    expect(html).toContain('calc(-50% + 3.00px)')
  })

  it('legt einen Behälter nur in derselben Ansicht auf ein Bild', () => {
    const container = { key: 'ab', look: gear({ top: picture('ab-oben') }) }
    expect(truck({ container }).html).toContain('ab-oben')
    expect(truck({ look: { top: picture('wlf', { ratio: 3 }) }, container }).loads).toBe(true)
    expect(truck({ look: { side: picture('wlf') }, container }).loads).toBe(false)
    // Auf ein eigenes Bild passt der gezeichnete Behälter nicht.
    expect(truck({ look: { top: picture('wlf') }, container: { key: 'ab' } }).loads).toBe(false)
  })
})

describe('Anhänger im Pack', () => {
  const content = (equipment: Record<string, EquipmentLook>) => ({ name: 'P', description: '', content: { vehicles: {}, equipment, icons: {}, banners: {} } })

  it('führt Abstände und Bilder von zwei Bearbeitern zusammen', () => {
    const base = content({ anh: gear({ side: picture('a') }) })
    const merged = mergePacks(base, content({ anh: gear({ side: picture('a'), shift: 5 }) }), content({ anh: gear({ side: picture('neu'), lift: 2 }) }))
    expect(merged.content.equipment.anh).toEqual(gear({ side: picture('neu'), shift: 5, lift: 2 }))
    expect(mergePacks(base, content({}), base).content.equipment).toEqual({})
  })

  it('findet das Aussehen über Wache und Konto', () => {
    const packs = [{ id: 1, content: content({ anh: gear({ side: picture('konto') }) }).content }]
    const looks = looksOf({ packs, players: [{ userId: 7, packId: 1, stations: [] }] }, 7, true)
    expect(looks.equipment(7, 3, 'anh')?.side?.image).toBe('konto')
    expect(looks.equipment(7, 3, 'ab')).toBeUndefined()
  })
})

describe('Größe auf der Karte', () => {
  /** Meter je Bildpunkt in der Mitte Deutschlands. */
  const meters = (zoom: number) => (156_543 * Math.cos((51 * Math.PI) / 180)) / 2 ** zoom
  /** So lange braucht ein Fahrzeug bei 100 km/h für die eigene gezeichnete Länge. */
  const seconds = (zoom: number, large = false) => (28 * vehicleScaleAt(zoom, large) * meters(zoom)) / (100 / 3.6)

  it('lässt 100 km/h beim Mitfahren schnell aussehen', () => {
    for (const zoom of [RIDE_ZOOM, RIDE_ZOOM + 1, RIDE_ZOOM + 2]) expect(seconds(zoom)).toBeLessThan(0.5)
    expect(seconds(RIDE_ZOOM, true)).toBeGreaterThan(0.8)
  })

  it('wird beim Heranzoomen nie kleiner', () => {
    for (let zoom = 6; zoom < 20; zoom++) expect(vehicleScaleAt(zoom + 1)).toBeGreaterThanOrEqual(vehicleScaleAt(zoom))
  })
})
