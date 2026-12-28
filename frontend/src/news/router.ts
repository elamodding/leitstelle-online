import { shallowRef } from 'vue'
import { startNav } from '@/site/nav'

export type Route = { name: 'missing' } | { name: 'list'; kind: string; page: number } | { name: 'page'; kind: string; key: string }

export const KINDS = ['updates', 'events', 'ankuendigungen']

export function parse(path: string, query: string): Route {
  const page = Math.max(1, Number.parseInt(new URLSearchParams(query).get('seite') ?? '1') || 1)
  if (path === '/' || path === '/news.html') return { name: 'list', kind: '', page }
  const [, kind = '', key, more] = path.replace(/\/$/, '').split('/')
  if (!KINDS.includes(kind) || more !== undefined) return { name: 'missing' }
  return key ? { name: 'page', kind, key: decodeURIComponent(key) } : { name: 'list', kind, page }
}
export const listPath = (kind: string, page = 1) => `/${kind}${page > 1 ? `?seite=${page}` : ''}`

export const route = shallowRef<Route>({ name: 'list', kind: '', page: 1 })
export const startRouter = () => startNav(() => { route.value = parse(location.pathname, location.search) })
