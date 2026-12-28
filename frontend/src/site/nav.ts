/** Wechsel zwischen den Seiten einer Website, ohne neu zu laden. */
let arrive = () => {}
let shown = ''
const here = () => location.pathname + location.search + location.hash

/** Wer gerade schreibt, wird vor dem Verlassen gefragt. */
const guards = new Set<() => boolean>()
/** @returns hebt die Sperre wieder auf */
export function holdWhile(check: () => boolean): () => void {
  guards.add(check)
  return () => guards.delete(check)
}
const mayLeave = () => [...guards].every((check) => check())

export function go(path: string, replace = false) {
  if (!replace && !mayLeave()) return
  history[replace ? 'replaceState' : 'pushState'](null, '', path)
  shown = path
  arrive()
  if (!replace) scrollTo(0, 0)
}

/** @param onArrive läuft nach jedem Wechsel, auch über „Zurück“ */
export function startNav(onArrive: () => void) {
  arrive = onArrive
  shown = here()
  arrive()
  addEventListener('popstate', () => {
    if (!mayLeave()) return history.pushState(null, '', shown)
    shown = here()
    arrive()
  })
  // Jeder gewöhnliche Klick auf einen Link innerhalb der Website wechselt ohne Neuladen.
  document.addEventListener('click', (event) => {
    const link = (event.target as Element | null)?.closest?.('a')
    if (!link || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
    if (link.origin !== location.origin || link.target === '_blank' || link.pathname.startsWith('/api/')) return
    event.preventDefault()
    go(link.pathname + link.search + link.hash)
  })
}
