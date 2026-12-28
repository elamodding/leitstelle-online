import { shallowRef } from 'vue'
import { request } from '@/lib/api'
import { formatDate, formatSpan } from '@/lib/format'
import type { Entry, Info } from './types'

export { useLoad } from '@/site/load'
export const newsGet = <T>(path: string) => request<T>('GET', `/api/v1/news/web${path}`)
export const info = shallowRef<Info | null>(null)
export const loadInfo = async () => { info.value = await newsGet<Info>('') }
export const title = (text?: string) => { document.title = text ? `${text} – Leitstelle-Live News` : 'Leitstelle-Live News' }

const time = (at: string) => new Date(at).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })
/** Wann etwas war oder ist, bei Events mit beiden Enden. */
export function when(e: Entry): string {
  if (!e.at) return ''
  if (!e.until) return formatDate(e.at)
  const [from, to] = [formatDate(e.at), formatDate(e.until)]
  return from === to ? `${from}, ${time(e.at)} bis ${time(e.until)} Uhr` : `${from}, ${time(e.at)} Uhr bis ${to}, ${time(e.until)} Uhr`
}
/** Wie lange es noch dauert, bis ein Event beginnt oder endet. */
export function left(e: Entry, now = Date.now()): string {
  const target = e.phase === 'SOON' ? e.at : e.phase === 'RUNNING' ? e.until : undefined
  const seconds = target ? (Date.parse(target) - now) / 1000 : 0
  if (seconds <= 0) return ''
  // Ab einem Tag reichen Stunden, sonst Minuten.
  const step = seconds >= 86_400 ? 3600 : 60
  const span = formatSpan(Math.max(1, Math.floor(seconds / step)) * step)
  return e.phase === 'SOON' ? `beginnt in ${span.replace('Tage', 'Tagen')}` : `noch ${span}`
}
