import { afterEach, beforeEach, expect, it, vi } from 'vitest'

/** Kleiner Nachbau des Browserverlaufs. */
function browser() {
  const entries: unknown[] = [null]
  let at = 0
  let listener: ((event: PopStateEvent) => void) | undefined
  vi.stubGlobal('window', { addEventListener: (_: string, l: typeof listener) => (listener = l), removeEventListener: () => (listener = undefined) })
  vi.stubGlobal('history', {
    get state() { return entries[at] },
    pushState(state: unknown) { entries.splice(++at, Infinity, state) },
  })
  return { count: () => entries.length - 1, back() { at--; listener?.({ state: entries[at] } as PopStateEvent); vi.runAllTimers() } }
}
beforeEach(() => { vi.useFakeTimers(); vi.resetModules() })
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals() })

it('schließt mit „Zurück“ immer nur das oberste Fenster', async () => {
  const page = browser()
  const { openLayer, startBack } = await import('@/lib/back')
  startBack()
  const closed: string[] = []
  const a = openLayer(() => { closed.push('a'); a() })
  const b = openLayer(() => { closed.push('b'); b() })
  page.back()
  expect(closed).toEqual(['b'])
  page.back()
  expect(closed).toEqual(['b', 'a'])
})

it('braucht für das nächste Fenster keinen neuen Eintrag, wenn einer übrig ist', async () => {
  const page = browser()
  const { openLayer, startBack } = await import('@/lib/back')
  startBack()
  for (let i = 0; i < 5; i++) openLayer(() => undefined)()
  expect(page.count()).toBe(1)
})

it('schließt beim ersten „Zurück“, auch wenn Einträge von früher übrig sind', async () => {
  const page = browser()
  const { openLayer, startBack } = await import('@/lib/back')
  startBack()
  const a = openLayer(() => undefined)
  const b = openLayer(() => undefined)
  b()
  a()
  const close = vi.fn()
  openLayer(close)
  page.back()
  expect(close).toHaveBeenCalledTimes(1)
})

it('merkt sich ein Fenster, das offen bleiben will', async () => {
  const page = browser()
  const { openLayer, startBack } = await import('@/lib/back')
  startBack()
  const ask = vi.fn()
  openLayer(ask)
  page.back()
  page.back()
  expect(ask).toHaveBeenCalledTimes(2)
})

it('lässt den Verlauf außerhalb des Spiels in Ruhe', async () => {
  const page = browser()
  const { openLayer } = await import('@/lib/back')
  openLayer(() => undefined)
  expect(page.count()).toBe(0)
})
