const EDGE = 8

/** Platz für ein Menü neben der Seitenleiste: auf der Seite mit Raum und ganz im Bild. */
export function besideRail(button: HTMLElement, box: HTMLElement): Record<string, string> {
  const from = button.getBoundingClientRect()
  const left = from.left < window.innerWidth / 2 ? from.right + EDGE : from.left - EDGE - box.offsetWidth
  return { left: `${left}px`, top: `${Math.max(EDGE, Math.min(from.top, window.innerHeight - EDGE - box.offsetHeight))}px` }
}
