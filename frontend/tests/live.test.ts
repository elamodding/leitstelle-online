import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { connectLive, watchSleep } from '@/lib/live'

describe('Aufwachen nach dem Sperren', () => {
  const page = Object.assign(new EventTarget(), { hidden: false })
  let back: ReturnType<typeof vi.fn<(asleep: boolean) => void>>
  let stop: () => void

  const hide = (hidden: boolean) => {
    page.hidden = hidden
    page.dispatchEvent(new Event('visibilitychange'))
  }

  beforeEach(() => {
    vi.useFakeTimers()
    page.hidden = false
    vi.stubGlobal('document', page)
    vi.stubGlobal('window', new EventTarget())
    back = vi.fn()
    stop = watchSleep(back)
  })
  afterEach(() => {
    stop()
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })

  it('erneuert nach langer Pause die Verbindung, nach kurzer nur den Stand', () => {
    hide(true)
    vi.advanceTimersByTime(5000)
    hide(false)
    expect(back).toHaveBeenLastCalledWith(false)

    hide(true)
    vi.advanceTimersByTime(60_000)
    expect(back).toHaveBeenCalledTimes(1)
    hide(false)
    expect(back).toHaveBeenLastCalledWith(true)
    expect(back).toHaveBeenCalledTimes(2)
  })

  it('bemerkt eine angehaltene Seite auch ohne Meldung des Geräts', () => {
    vi.advanceTimersByTime(60_000)
    expect(back).not.toHaveBeenCalled()
    vi.setSystemTime(Date.now() + 60_000)
    vi.advanceTimersByTime(2000)
    expect(back).toHaveBeenCalledExactlyOnceWith(true)
  })

  it('erneuert, sobald das Netz wieder da ist, und nach dem Ende nie mehr', () => {
    window.dispatchEvent(new Event('online'))
    expect(back).toHaveBeenLastCalledWith(true)
    stop()
    window.dispatchEvent(new Event('online'))
    hide(false)
    expect(back).toHaveBeenCalledTimes(1)
  })
})

describe('Verbindung beenden', () => {
  it('meldet nach dem Abmelden nichts mehr', () => {
    vi.stubGlobal('location', { protocol: 'https:', host: 'spiel.test' })
    const sockets: Socket[] = []
    class Socket {
      static readonly OPEN = 1
      readyState = 1
      onopen?: () => void
      onclose?: (event: unknown) => void
      onmessage?: (event: unknown) => void
      send = vi.fn()
      close = vi.fn()
      constructor() { sockets.push(this) }
    }
    vi.stubGlobal('WebSocket', Socket)
    vi.useFakeTimers()
    const handlers = { connected: vi.fn(), disconnected: vi.fn(), event: vi.fn() }
    const live = connectLive(['/user/queue/state'], handlers)
    return vi.advanceTimersByTimeAsync(10).then(() => {
      expect(sockets).toHaveLength(1)
      sockets[0]?.onopen?.()
      sockets[0]?.onmessage?.({ data: 'CONNECTED\nversion:1.2\nheart-beat:0,0\n\n\0' })
      expect(handlers.connected).toHaveBeenCalledOnce()
      live.stop()
      sockets[0]?.onclose?.({ code: 1000, reason: '' })
      expect(handlers.disconnected).not.toHaveBeenCalled()
    }).finally(() => {
      vi.unstubAllGlobals()
      vi.useRealTimers()
    })
  })
})
