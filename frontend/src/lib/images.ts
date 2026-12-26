/** Pausen vor den nächsten Versuchen in Millisekunden. */
const PAUSES = [2_000, 8_000, 20_000]

/**
 * Lädt Bilder vom Spielserver nach, die beim ersten Mal nicht kamen, etwa bei schlechtem Netz. Der Browser versucht es nicht
 * selbst noch einmal, und Zeichen auf der Karte entstehen nur einmal. Das Ereignis steigt nicht auf, deshalb `capture`.
 */
export function retryImages(root: Document = document) {
  const tries = new WeakMap<HTMLImageElement, { src: string; count: number }>()
  root.addEventListener('error', (event) => {
    const image = event.target
    if (!(image instanceof HTMLImageElement)) return
    const src = image.getAttribute('src') ?? ''
    if (!src.startsWith('/api/v1/')) return
    const before = tries.get(image)
    const count = before?.src === src ? before.count : 0
    const pause = PAUSES[count]
    if (pause === undefined) return
    tries.set(image, { src, count: count + 1 })
    setTimeout(() => {
      if (image.isConnected && image.getAttribute('src') === src) image.setAttribute('src', src)
    }, pause)
  }, true)
}
