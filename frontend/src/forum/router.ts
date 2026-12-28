import { shallowRef } from 'vue'

/** `page` 0 heißt beim Thema: dort, wo es ungelesen weitergeht. */
export type Route =
  | { name: 'home' } | { name: 'missing' }
  | { name: 'board'; id: number; page: number; write: boolean }
  | { name: 'topic'; id: number; page: number; post: number | null }
  | { name: 'search'; q: string }
  | { name: 'signIn'; code: string; state: string; next: string }

const count = (value: string | null, fallback: number) => (value && /^\d{1,15}$/.test(value) ? Number(value) : fallback)

export function parse(path: string, query: string): Route {
  const q = new URLSearchParams(query)
  if (path === '/' || path === '/forum.html') return { name: 'home' }
  if (path === '/suche') return { name: 'search', q: q.get('q') ?? '' }
  if (path === '/anmelden') return { name: 'signIn', code: q.get('code') ?? '', state: q.get('state') ?? '', next: local(q.get('weiter')) }
  const found = /^\/(bereich|thema)\/(\d{1,15})(?:-[^/]*)?\/?$/.exec(path)
  if (!found) return { name: 'missing' }
  const id = Number(found[2])
  return found[1] === 'bereich' ? { name: 'board', id, page: Math.max(1, count(q.get('seite'), 1)), write: q.has('neu') }
    : { name: 'topic', id, page: count(q.get('seite'), 0), post: count(q.get('beitrag'), 0) || null }
}

/** Nur Pfade auf dieser Seite, sonst führte ein fremder Link nach der Anmeldung irgendwohin. */
export const local = (path: string | null) => (path && /^\/(?![/\\])/.test(path) ? path : '/')

/** Lesbarer Pfad, gleich gebaut wie auf dem Server. Es zählt nur die Zahl. */
export function pathTo(kind: 'bereich' | 'thema', id: number, name: string, query: Record<string, string | number | undefined> = {}): string {
  const slug = name.toLowerCase().replace(/ä/g, 'ae').replace(/ö/g, 'oe').replace(/ü/g, 'ue').replace(/ß/g, 'ss').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
    .slice(0, 60).replace(/-$/, '')
  const rest = new URLSearchParams(Object.entries(query).filter(([, v]) => v !== undefined).map(([k, v]) => [k, String(v)]))
  return `/${kind}/${id}${slug ? `-${slug}` : ''}${rest.size ? `?${rest}` : ''}`
}

const now = () => parse(location.pathname, location.search)
export const route = shallowRef<Route>({ name: 'home' })

/** Wer gerade schreibt, wird vor dem Verlassen gefragt. */
const guards = new Set<() => boolean>()
/** @returns hebt die Sperre wieder auf */
export function holdWhile(check: () => boolean): () => void {
  guards.add(check)
  return () => guards.delete(check)
}
const mayLeave = () => [...guards].every((check) => check())

let shown = ''
export function go(path: string, replace = false) {
  if (!replace && !mayLeave()) return
  history[replace ? 'replaceState' : 'pushState'](null, '', path)
  shown = path
  route.value = now()
  if (!replace) scrollTo(0, 0)
}

export function startRouter() {
  shown = location.pathname + location.search + location.hash
  route.value = now()
  addEventListener('popstate', () => {
    if (!mayLeave()) return history.pushState(null, '', shown)
    shown = location.pathname + location.search + location.hash
    route.value = now()
  })
  // Jeder gewöhnliche Klick auf einen Link innerhalb des Forums wechselt ohne Neuladen.
  document.addEventListener('click', (event) => {
    const link = (event.target as Element | null)?.closest?.('a')
    if (!link || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
    if (link.origin !== location.origin || link.target === '_blank' || link.pathname.startsWith('/api/')) return
    event.preventDefault()
    go(link.pathname + link.search + link.hash)
  })
}
