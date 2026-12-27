import { describe, expect, it } from 'vitest'
import { cut, headroom, mergeSounds, PLACES, RATE, RECIPES, render, secondsOf, summaryOf, wave, type SoundState } from '@/lib/soundpack'
import type { SoundContent } from '@/lib/types'
import { CHANNELS, gainOf, readVolumes } from '@/lib/volume'

const sound = (file: string, volume = 100) => ({ file, volume })
const state = (content: Partial<SoundContent>, name = 'Pack'): SoundState => ({ name, description: '', content: { sounds: {}, horns: {}, ...content } })

describe('Lautstärken', () => {
  it('nimmt für Fehlendes und Kaputtes 100 Prozent', () => {
    for (const text of [null, 'kaputt', 'null', '{"horn":"laut"}']) expect(Object.values(readVolumes(text)).every((v) => v === 100)).toBe(true)
    expect(Object.keys(readVolumes(null))).toEqual(CHANNELS.map((c) => c.key))
  })
  it('hält gespeicherte Werte in den Grenzen', () => {
    expect(readVolumes('{"horn":20,"chat":-5,"voice":900}')).toMatchObject({ horn: 20, chat: 0, voice: 150, master: 100 })
  })
  it('ist bei 0 still und bei 100 unverändert', () => {
    expect([gainOf(0), gainOf(100)]).toEqual([0, 1])
    expect(gainOf(50)).toBeLessThan(0.5)
  })
})

describe('Soundpack', () => {
  it('fasst den Inhalt zusammen', () => {
    expect(summaryOf({ sounds: {}, horns: {} })).toBe('noch leer')
    expect(summaryOf({ sounds: { ring: sound('a'), 'horn-fire': sound('b') }, horns: { rtw: sound('c') } })).toBe('1 Ton, 2 Hörner')
  })
  it('hat für jede Stelle einen eigenen Schlüssel', () => {
    const keys = PLACES.flatMap((g) => g.places.map((p) => p.key))
    expect(new Set(keys).size).toBe(keys.length)
  })
  it('führt gleichzeitige Änderungen zusammen', () => {
    const base = state({ sounds: { ring: sound('a'), chat: sound('b') } })
    const mine = state({ sounds: { ring: sound('neu') } })
    const theirs = state({ sounds: { ring: sound('a', 50), chat: sound('b'), alert: sound('c') }, horns: { rtw: sound('d') } }, 'Anders')
    expect(mergeSounds(base, mine, theirs)).toEqual(state({ sounds: { ring: sound('neu'), alert: sound('c') }, horns: { rtw: sound('d') } }, 'Anders'))
  })
})

describe('Töne', () => {
  it('schneidet zu, mischt die Kanäle und blendet die Ränder aus', () => {
    const left = new Float32Array(RATE).fill(0.8)
    const right = new Float32Array(RATE).fill(0.4)
    const piece = cut([left, right], 0.25, 0.75)
    expect(piece.length).toBe(RATE / 2)
    expect(piece[0]).toBe(0)
    expect(piece[1000]).toBeCloseTo(0.6)
    expect(headroom(piece) * 0.6).toBeCloseTo(0.95)
    expect(headroom(new Float32Array(10))).toBe(1)
    expect(cut([left], 5, 9).length).toBe(0)
  })
  it('schreibt eine WAV-Datei, wie sie der Server verlangt', () => {
    const view = new DataView(wave(Float32Array.of(0, 1, -1)))
    expect(view.byteLength).toBe(50)
    expect([view.getUint16(20, true), view.getUint16(22, true), view.getUint32(24, true), view.getUint16(34, true), view.getUint32(40, true)]).toEqual([1, 1, RATE, 16, 6])
    expect([view.getInt16(46, true), view.getInt16(48, true)]).toEqual([32767, -32767])
  })
  it('rechnet jeden Vorschlag aus, ohne zu übersteuern', () => {
    for (const { recipe } of RECIPES) {
      const samples = render(recipe)
      expect(samples.length / RATE).toBeCloseTo(secondsOf(recipe), 2)
      expect(samples.some((s) => Math.abs(s) > 0.2)).toBe(true)
      expect(samples.every((s) => Math.abs(s) <= 1)).toBe(true)
    }
  })
  it('lässt Pausen still', () => {
    expect(render({ waveform: 'square', repeat: 1, steps: [{ frequency: 0, second: 0, to: 0, ms: 100 }] }).every((s) => s === 0)).toBe(true)
  })
})
