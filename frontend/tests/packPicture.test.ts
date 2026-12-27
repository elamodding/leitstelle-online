import { describe, expect, it } from 'vitest'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import PackPicture from '@/components/PackPicture.vue'
import type { Picture } from '@/lib/types'

const picture: Picture = { image: 'abc', ratio: 0.5, size: 1, cycle: 1000, right: false, lights: [] }

const html = (props: { lit?: boolean; height?: number }) => renderToString(createSSRApp(PackPicture, { picture, ...props }))

describe('PackPicture', () => {
  it('ist ohne Blaulicht nur ein Bild, sonst verrutscht es in Safari in Tabellen', async () => {
    const image = await html({ height: 44 })
    expect(image).toMatch(/^<img [^>]*class="pack-image"[^>]*>$/)
    expect(image).toContain('max-width:88px')
  })
  it('behält mit Blaulicht den Rahmen für die Leuchten', async () => {
    expect(await html({ lit: true })).toMatch(/^<div class="pack-picture lit"/)
  })
  it('zeigt Rotoren auch am Boden und lässt sie erst im Flug drehen', async () => {
    const heli: Picture = { ...picture, motion: { rotors: [{ x: 0.5, y: 0.25, size: 1.5, blades: 3, color: '#101010', turnMs: 400, flat: false }], frames: [], frameMs: 100 } }
    const render = (props: object) => renderToString(createSSRApp(PackPicture, { picture: heli, ...props }))
    const ground = await render({})
    expect(ground).toMatch(/^<div class="pack-picture"/)
    expect(ground).toContain('--turn:400ms')
    expect(ground.match(/<path /g)).toHaveLength(3)
    expect(await render({ flying: true })).toContain('class="pack-picture flying"')
  })
})
