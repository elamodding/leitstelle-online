import { describe, expect, it } from 'vitest'
import { fit, MIN_WIDTH, RATIO, readPlace, youtubeOf, youtubeShape, type VideoPlace } from '@/lib/videoWindow'

describe('Video-Fenster', () => {
  it('fängt mit dem üblichen Platz an, wenn nichts oder Unsinn gespeichert ist', () => {
    const start = readPlace(null)
    expect(start).toMatchObject({ open: false, muted: true })
    expect(readPlace('kaputt')).toEqual(start)
    expect(readPlace('null')).toEqual(start)
    expect(readPlace('{"x":"5","width":null,"open":1}')).toEqual(start)
    expect(readPlace('{"x":7,"open":true,"muted":false}')).toEqual({ ...start, x: 7, open: true, muted: false })
  })

  it('bleibt ganz auf dem Bildschirm und behält das Hochformat', () => {
    const place: VideoPlace = { source: { kind: 'TEAM' }, open: true, x: 5000, y: -30, width: 5000, muted: true }
    const { x, y, width } = fit(place, { width: 1200, height: 800 })
    expect(width * RATIO).toBeLessThanOrEqual(800)
    expect(x + width).toBe(1200)
    expect(y).toBe(0)
    expect(fit({ ...place, width: 1 }, { width: 1200, height: 800 }).width).toBe(MIN_WIDTH)
    expect(fit({ ...place, x: 40, y: 50, width: 300 }, { width: 1200, height: 800 })).toMatchObject({ x: 40, y: 50, width: 300 })
  })

  it('lässt YouTube nie kleiner werden als erlaubt', () => {
    for (const portrait of [true, false]) {
      const shape = youtubeShape(portrait)
      const { width } = fit({ ...readPlace(null), width: 10 }, { width: 1200, height: 800 }, shape)
      expect(Math.min(width, width * shape.ratio)).toBeGreaterThanOrEqual(200)
    }
  })

  it('merkt sich nur brauchbare Quellen', () => {
    expect(readPlace('{"source":{"kind":"YOUTUBE","id":"aqz-KE-bpKQ","name":"Hase","portrait":true}}').source).toEqual({ kind: 'YOUTUBE', id: 'aqz-KE-bpKQ', name: 'Hase', portrait: true })
    expect(readPlace('{"source":{"kind":"FILE","id":"../../x"}}').source).toEqual({ kind: 'TEAM' })
  })

  it('erkennt alle üblichen Links zu YouTube', () => {
    const id = 'aqz-KE-bpKQ'
    for (const link of [`https://www.youtube.com/watch?v=${id}`, `https://m.youtube.com/watch?app=desktop&v=${id}&t=12s`, `youtu.be/${id}?si=abc`, `https://youtube.com/live/${id}`, ` https://www.youtube-nocookie.com/embed/${id} `]) {
      expect(youtubeOf(link)).toEqual({ id, portrait: false })
    }
    expect(youtubeOf(`https://youtube.com/shorts/${id}?feature=share`)).toEqual({ id, portrait: true })
    for (const other of ['', 'https://www.youtube.com/@kanal', 'https://www.youtube.com/watch?v=kurz', `https://boese.example/watch?v=${id}`, `https://youtu.be/${id}zuviel`]) expect(youtubeOf(other)).toBeUndefined()
  })
})
