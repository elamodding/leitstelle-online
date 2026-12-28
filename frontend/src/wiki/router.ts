import { shallowRef } from 'vue'
import { startNav } from '@/site/nav'

/** Filter einer Liste, so wie sie in der Adresse stehen. */
export interface Filter { org?: string; gruppe?: string; art?: string; q?: string; sort?: string; ab?: string; seite?: string }
export type Route =
  | { name: 'home' } | { name: 'missing' }
  | { name: 'search'; q: string }
  | { name: 'list'; section: string; filter: Filter }
  | { name: 'page'; section: string; key: string }

export const SECTIONS = ['fahrzeuge', 'gebaeude', 'ausruestung', 'lehrgaenge', 'einsaetze', 'anleitungen']
const KEYS = ['org', 'gruppe', 'art', 'q', 'sort', 'ab', 'seite'] as const

export function parse(path: string, query: string): Route {
  const q = new URLSearchParams(query)
  if (path === '/' || path === '/wiki.html') return { name: 'home' }
  if (path === '/suche') return { name: 'search', q: q.get('q') ?? '' }
  const [, section = '', key, more] = path.replace(/\/$/, '').split('/')
  if (!SECTIONS.includes(section) || more !== undefined) return { name: 'missing' }
  if (key) return { name: 'page', section, key }
  return { name: 'list', section, filter: Object.fromEntries(KEYS.filter((k) => q.has(k)).map((k) => [k, q.get(k)!])) }
}

/** Adresse einer Liste. Was leer ist, steht nicht darin, die Gruppe „Alltag“ hat aber einen leeren Schlüssel und zählt darum mit. */
export function listPath(section: string, filter: Filter): string {
  const q = new URLSearchParams()
  for (const key of KEYS) if (filter[key] || (key === 'gruppe' && filter[key] !== undefined)) q.set(key, filter[key]!)
  return `/${section}${q.size ? `?${q}` : ''}`
}

export { go } from '@/site/nav'
export const route = shallowRef<Route>({ name: 'home' })
export const startRouter = () => startNav(() => { route.value = parse(location.pathname, location.search) })
