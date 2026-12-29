import { beforeEach, describe, expect, it, vi } from 'vitest'

const store = new Map<string, string>()
vi.stubGlobal('localStorage', { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => store.set(k, v), removeItem: (k: string) => store.delete(k) })
const api = { deviceData: vi.fn(), allowDeviceData: vi.fn(), reportDevice: vi.fn() }
class ApiError extends Error { constructor(readonly status: number) { super() } }
vi.mock('@/lib/api', () => ({ api, ApiError }))
const measure = vi.fn()
vi.mock('@/lib/quality', () => ({ measure, testing: { value: false }, chosenQuality: { value: 'high' } }))
vi.stubGlobal('navigator', { userAgent: 'Mozilla/5.0 (Windows NT 10.0) Chrome/143.0.0.0 Safari/537.36', maxTouchPoints: 0, hardwareConcurrency: 8 })
vi.stubGlobal('screen', { width: 1080, height: 1920 })
vi.stubGlobal('devicePixelRatio', 1.25)
vi.stubGlobal('document', { createElement: () => ({ getContext: () => null }) })
const { allowDevice, browserOf, deviceData, gpuName, kindOf, loadDevices, reportLater, systemOf } = await import('@/lib/device')

describe('Name der Grafikkarte', () => {
  it.each([
    ['ANGLE (NVIDIA, NVIDIA GeForce RTX 3060 (0x00002504) Direct3D11 vs_5_0 ps_5_0, D3D11)', 'NVIDIA GeForce RTX 3060'],
    ['ANGLE (AMD, AMD Radeon(TM) Graphics (0x00001638) Direct3D11 vs_5_0 ps_5_0, D3D11)', 'AMD Radeon Graphics'],
    ['ANGLE (Intel, Mesa Intel(R) UHD Graphics 620 (KBL GT2), OpenGL 4.6)', 'Intel UHD Graphics 620 (KBL GT2)'],
    ['ANGLE (Apple, ANGLE Metal Renderer: Apple M1, Unspecified Version)', 'Apple M1'],
    ['ANGLE (NVIDIA, Vulkan 1.3.242 (NVIDIA NVIDIA GeForce GTX 1050 (0x00001C81)), NVIDIA-535.0.0.0)', 'NVIDIA GeForce GTX 1050'],
    ['ANGLE (NVIDIA GeForce GTX 1050 Direct3D11 vs_5_0 ps_5_0)', 'NVIDIA GeForce GTX 1050'],
    ['NVIDIA GeForce GTX 980, or similar', 'NVIDIA GeForce GTX 980'],
    ['NVIDIA GeForce GTX 970/PCIe/SSE2', 'NVIDIA GeForce GTX 970'],
    ['Adreno (TM) 640', 'Adreno 640'], ['Mali-G78', 'Mali-G78'], ['Apple GPU', 'Apple GPU'],
    ['ANGLE (Google, Vulkan 1.3.0 (SwiftShader Device (Subzero) (0x0000C0DE)), SwiftShader driver)', 'Ohne Grafikkarte (Software)'],
    ['ANGLE (Microsoft, Microsoft Basic Render Driver (0x0000008C) Direct3D11 vs_5_0 ps_5_0, D3D11)', 'Ohne Grafikkarte (Software)'],
  ])('%s', (raw, name) => expect(gpuName(raw)).toBe(name))
  it('bleibt kurz und ohne Steuerzeichen', () => {
    expect(gpuName('Karte\n' + 'x'.repeat(200))).toHaveLength(80)
    expect(gpuName('Karte\n1')).toBe('Karte 1')
    expect([gpuName(''), gpuName(null)]).toEqual([undefined, undefined])
  })
})

describe('Gerät und Browser', () => {
  it.each([
    ['Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0', 0, 'Windows', 'COMPUTER', 'Edge 143'],
    ['Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.1 Safari/605.1.15', 5, 'iPadOS', 'TABLET', 'Safari 26'],
    ['Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.1 Safari/605.1.15', 0, 'macOS', 'COMPUTER', 'Safari 26'],
    ['Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/143.0.0 Mobile/15E148 Safari/604.1', 5, 'iOS', 'PHONE', 'Chrome 143'],
    ['Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/28.0 Chrome/130.0.0.0 Mobile Safari/537.36', 5, 'Android', 'PHONE', 'Samsung Internet 28'],
    ['Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36', 5, 'Android', 'TABLET', 'Chrome 143'],
    ['Mozilla/5.0 (X11; Linux x86_64; rv:145.0) Gecko/20100101 Firefox/145.0', 0, 'Linux', 'COMPUTER', 'Firefox 145'],
  ])('%s', (agent, touch, system, kind, browser) => expect([systemOf(agent, touch), kindOf(agent, system), browserOf(agent)]).toEqual([system, kind, browser]))
})

describe('Erlaubnis', () => {
  beforeEach(() => { store.clear(); vi.clearAllMocks(); vi.useFakeTimers(); deviceData.state = undefined })
  it('liest und sendet ohne Erlaubnis nichts', async () => {
    api.deviceData.mockResolvedValue({ available: true, devices: [] })
    const stop = reportLater(() => 7)
    await vi.advanceTimersByTimeAsync(600_000)
    stop()
    expect(api.deviceData).toHaveBeenCalledOnce()
    expect(api.reportDevice).not.toHaveBeenCalled()
    expect(store.size).toBe(0)
  })
  it('vergisst die Nummer des Geräts mit der Erlaubnis', async () => {
    store.set('deviceId.7', 'x').set('deviceId.8', 'y')
    api.allowDeviceData.mockResolvedValue({ available: true, allowed: false, devices: [] })
    await allowDevice(7, false)
    expect([...store.keys()]).toEqual(['deviceId.8'])
    api.deviceData.mockResolvedValue({ available: true, allowed: false, devices: [] })
    await loadDevices(8)
    expect(store.size).toBe(0)
  })
  const yes = { available: true, allowed: true, devices: [] }
  it('misst und sendet mit Erlaubnis genau einmal', async () => {
    api.deviceData.mockResolvedValue(yes)
    api.reportDevice.mockResolvedValue(undefined)
    measure.mockResolvedValueOnce(undefined).mockResolvedValue({ fps: 59.6 })
    reportLater(() => 7)
    await vi.advanceTimersByTimeAsync(600_000)
    expect(api.reportDevice).toHaveBeenCalledOnce()
    const [id, device] = api.reportDevice.mock.calls[0]!
    expect(id).toBe(store.get('deviceId.7'))
    expect(device).toMatchObject({ kind: 'COMPUTER', system: 'Windows', browser: 'Chrome 143', cores: 8, width: 1920, height: 1080, ratio: 1.25, fps: 60 })
  })
  it('sendet nicht mehr, wenn die Erlaubnis während der Messung auf einem anderen Gerät endet', async () => {
    api.deviceData.mockResolvedValueOnce(yes).mockResolvedValue({ available: true, allowed: false, devices: [] })
    measure.mockResolvedValue({ fps: 60 })
    reportLater(() => 7)
    await vi.advanceTimersByTimeAsync(600_000)
    expect(api.reportDevice).not.toHaveBeenCalled()
    expect(store.size).toBe(0)
  })
  it('wirft die Nummer weg, wenn der Server ablehnt', async () => {
    api.deviceData.mockResolvedValue(yes)
    api.reportDevice.mockRejectedValue(new ApiError(409))
    measure.mockResolvedValue({ fps: 60 })
    reportLater(() => 7)
    await vi.advanceTimersByTimeAsync(600_000)
    expect(store.size).toBe(0)
  })
  it('meldet in einer Sitzung auf Zeit nichts', async () => {
    reportLater(() => undefined)
    await vi.advanceTimersByTimeAsync(600_000)
    expect(api.deviceData).not.toHaveBeenCalled()
  })
})
