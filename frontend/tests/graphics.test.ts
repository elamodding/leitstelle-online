import { describe, expect, it } from 'vitest'
import { fieldsOf } from '@/lib/call'
import { imagesOf, isNight, lightClass, looksOf, mapWidth, mergePacks, mirrored, opposite, packHitch, pictureOf, PRESETS, previewOf, STEPS, summaryOf } from '@/lib/graphics'
import { boundsOf, erase } from '@/lib/imaging'
import type { Designs, PackContent, Picture } from '@/lib/types'

const picture = (image: string): Picture => ({ image, ratio: 0.5, right: true, size: 1, cycle: 1000, lights: [] })
const pack = (id: number, content: Partial<PackContent>) => ({ id, content: { vehicles: {}, equipment: {}, icons: {}, banners: {}, ...content } })

const DESIGNS: Designs = {
  players: [
    { userId: 1, packId: 10, stations: [{ buildingId: 5, packId: 11 }, { buildingId: 6, packId: null, icon: 'eigenes' }] },
    { userId: 2, packId: 12, stations: [] },
  ],
  packs: [
    pack(10, { vehicles: { rtw: { side: picture('konto') }, lf: { side: picture('konto-lf') } }, icons: { wache: 'konto-symbol' } }),
    pack(11, { vehicles: { rtw: { side: picture('wache') } } }),
    pack(12, { vehicles: { rtw: { top: picture('fremd') } } }),
  ],
}

describe('Gemeinsames Bearbeiten', () => {
  const stand = (name: string, content: Partial<PackContent>) => ({ name, description: '', content: { vehicles: {}, equipment: {}, icons: {}, banners: {}, ...content } })
  const base = stand('Pack', { vehicles: { rtw: { side: picture('a') }, lf: { side: picture('b') } }, icons: { wache: 'x' } })

  it('behält die Änderungen von beiden', () => {
    const mine = stand('Pack', { vehicles: { rtw: { side: picture('neu') }, lf: { side: picture('b') } } })
    const theirs = stand('Neuer Name', { vehicles: { rtw: { side: picture('a'), top: picture('oben') }, elw: { side: picture('c') } }, icons: { wache: 'x', ils: 'y' } })
    const merged = mergePacks(base, mine, theirs)
    expect(merged.name).toBe('Neuer Name')
    expect(merged.content.vehicles.rtw?.side?.image).toBe('neu')
    expect(merged.content.vehicles.rtw?.top?.image).toBe('oben')
    expect(Object.keys(merged.content.vehicles).sort()).toEqual(['elw', 'rtw'])
    expect(merged.content.icons).toEqual({ ils: 'y' })
  })

  it('zieht bei derselben Stelle die eigene Änderung vor', () => {
    const merged = mergePacks(base, stand('Meins', { icons: { wache: 'ich' } }), stand('Deins', { icons: { wache: 'du' } }))
    expect(merged.name).toBe('Meins')
    expect(merged.content.icons.wache).toBe('ich')
    expect(merged.content.vehicles).toEqual({})
  })

  it('nimmt statt eines Bildes, das es im Pack nicht mehr gibt, das der anderen', () => {
    const mine = stand('Pack', { vehicles: { ...base.content.vehicles, rtw: { side: { ...picture('a'), size: 2 } } }, icons: { wache: 'weg' } })
    const theirs = stand('Pack', { vehicles: { ...base.content.vehicles, rtw: { side: picture('neu') } }, icons: {} })
    const merged = mergePacks(base, mine, theirs, (image) => image !== 'a' && image !== 'weg')
    expect(merged.content.vehicles.rtw?.side?.image).toBe('neu')
    expect(merged.content.icons).toEqual({})
  })

  it('behält die Abstände der anderen, wenn man selbst die Ansicht entfernt', () => {
    const before = stand('Pack', { equipment: { anh: { side: picture('a'), shift: 0, sideShift: 0, lift: 0, aside: 0 } } })
    const theirs = stand('Pack', { equipment: { anh: { side: picture('a'), top: picture('oben'), shift: 5, sideShift: 0, lift: 0, aside: 0 } } })
    expect(mergePacks(before, stand('Pack', {}), theirs).content.equipment.anh).toMatchObject({ top: { image: 'oben' }, shift: 5, sideShift: 0, lift: 0 })
  })
})

describe('Gestaltung', () => {
  const looks = looksOf(DESIGNS, 1, true)

  it('zieht das Pack der Wache dem des Kontos vor', () => {
    expect(looks.vehicle(1, 5, 'rtw')?.side?.image).toBe('wache')
    expect(looks.vehicle(1, 6, 'rtw')?.side?.image).toBe('konto')
    // Was im Pack der Wache fehlt, kommt aus dem des Kontos.
    expect(looks.vehicle(1, 5, 'lf')?.side?.image).toBe('konto-lf')
    expect(looks.vehicle(1, 5, 'elw')).toBeUndefined()
  })

  it('zeigt in Listen ohne Seitenansicht das Bild von oben', () => {
    expect(pictureOf(looks.vehicle(2, 9, 'rtw'))?.image).toBe('fremd')
    expect(pictureOf(looks.vehicle(1, 5, 'elw'))).toBeUndefined()
  })

  it('nimmt das eigene Symbol der Wache zuerst', () => {
    expect(looks.icon(1, 6, 'wache')).toBe('eigenes')
    expect(looks.icon(1, 5, 'wache')).toBe('konto-symbol')
    expect(looks.banner(1, 6, 'wache')).toBeUndefined()
  })

  it('zeigt fremde Gestaltung nur auf Wunsch', () => {
    expect(looks.vehicle(2, 9, 'rtw')?.top?.image).toBe('fremd')
    const own = looksOf(DESIGNS, 1, false)
    expect(own.vehicle(2, 9, 'rtw')).toBeUndefined()
    expect(own.vehicle(1, 9, 'rtw')?.side?.image).toBe('konto')
  })

  it('spiegelt nach der Fahrtrichtung und bleibt bei Nord und Süd ruhig', () => {
    expect(mirrored(90, true, true)).toBe(false)
    expect(mirrored(270, true, false)).toBe(true)
    expect(mirrored(90, false, false)).toBe(true)
    expect(mirrored(2, true, true)).toBe(true)
    expect(mirrored(181, true, false)).toBe(false)
  })

  it('setzt den Anhänger hinter ein Bild von oben', () => {
    expect(packHitch({ top: { ...picture('a'), ratio: 2, size: 2 } })).toBe(28.5)
    expect(mapWidth({ ...picture('a'), ratio: 0.1, size: 2.5 }, 'top')).toBe(75)
    expect(mapWidth({ ...picture('a'), ratio: 10, size: 2.5 }, 'side')).toBe(11)
    expect(packHitch({ side: picture('a') })).toBeUndefined()
  })

  it('kennt nur Muster mit 16 Takten', () => {
    for (const p of PRESETS) expect(p.pattern).toMatch(new RegExp(`^[01]{${STEPS}}$`))
    expect(opposite('1010000000000000')).toBe('0000000010100000')
  })

  it('fasst ein Pack zusammen', () => {
    expect(summaryOf(DESIGNS.packs[0]!.content)).toBe('2 Fahrzeuge, 1 Symbol')
    expect(summaryOf({ vehicles: {}, equipment: {}, icons: {}, banners: {} })).toBe('noch leer')
    expect(previewOf(DESIGNS.packs[2]!.content)).toHaveLength(1)
  })
})

describe('Freistellen', () => {
  /** Zeichnung aus Buchstaben: `.` weiß, `r` rot. */
  const pixels = (rows: string[]) => new Uint8ClampedArray(rows.join('').split('').flatMap((c) => (c === 'r' ? [200, 0, 0, 255] : [250, 250, 250, 255])))
  const alpha = (data: Uint8ClampedArray, width: number) =>
    data.reduce((text, v, i) => (i % 4 === 3 ? text + (v ? 'x' : ' ') + ((i + 1) % (width * 4) ? '' : '|') : text), '')

  it('löscht nur die zusammenhängende Fläche', () => {
    const data = pixels(['.....', '.rrr.', '.r.r.', '.rrr.', '.....'])
    erase(data, 5, 5, 0, 0, 10)
    expect(alpha(data, 5)).toBe('     | xxx | xxx | xxx |     |')
    expect(boundsOf(data, 5, 5)).toEqual([{ x: 1, y: 1 }, { x: 4, y: 4 }])
  })

  it('findet auf einem leeren Bild nichts', () => {
    const data = pixels(['..', '..'])
    erase(data, 2, 2, 1, 1, 10)
    expect(boundsOf(data, 2, 2)).toBeUndefined()
  })
})

describe('Notrufgespräch', () => {
  it('trägt eine Antwort in die passenden Felder ein', () => {
    expect(fieldsOf(['AGE', 'BREATHING', 'CONSCIOUSNESS'])).toEqual(['AGE', 'CONDITION'])
    expect(fieldsOf([])).toEqual(['NOTES'])
  })
})

describe('Bewegung im Flug', () => {
  const picture: Picture = { image: 'a', ratio: 1, right: false, size: 1, cycle: 1000, lights: [], motion: { rotors: [{ image: 'r', x: 0, y: 0, size: 1, blades: 2, color: '#000000', turnMs: 500, flat: false }], frames: ['b', 'c'], frameMs: 100 } }
  it('knows every image a view needs', () => {
    expect(imagesOf(picture)).toEqual(['a', 'b', 'c', 'r'])
    expect(imagesOf({ ...picture, motion: undefined })).toEqual(['a'])
  })
  it('drops only the images of an own change that are gone', () => {
    const state = (side: Picture) => ({ name: '', description: '', content: { equipment: {}, icons: {}, banners: {}, vehicles: { rth: { side } } } })
    const still = { ...picture, motion: undefined }
    const without = (gone: string) => mergePacks(state(still), state(picture), state(still), (id) => id !== gone).content.vehicles.rth!.side!.motion
    expect(without('a')).toBeUndefined()
    expect(without('c')).toMatchObject({ frames: ['b'], rotors: [{ image: 'r' }] })
    expect(without('r')).toMatchObject({ frames: ['b', 'c'], rotors: [{ blades: 2, image: undefined }] })
    expect(mergePacks(state(still), state(picture), state(still)).content.vehicles.rth!.side!.motion?.frames).toHaveLength(2)
  })

  it('kennt Leuchten für Nacht und Bremse', () => {
    const light = { x: 0, y: 0, size: 0.1, shape: 'ROUND', color: '#ff2a1f', pattern: '1'.repeat(16) } as const
    expect(lightClass(light)).toBe('light light-round')
    expect(lightClass({ ...light, when: 'BRAKE' })).toBe('light light-round on-brake')
    expect(isNight(Date.UTC(2026, 11, 27, 18))).toBe(true)
    expect(isNight(Date.UTC(2026, 5, 27, 16, 59))).toBe(false)
    expect(isNight(Date.UTC(2026, 11, 27, 5))).toBe(true)
  })
})
