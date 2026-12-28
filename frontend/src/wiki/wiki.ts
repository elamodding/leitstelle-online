import { shallowRef } from 'vue'
import { request } from '@/lib/api'
import { formatNumber, formatSpan } from '@/lib/format'
import type { Info, Unit } from './types'

export const wikiGet = <T>(path: string) => request<T>('GET', `/api/v1/wiki${path}`)
export const info = shallowRef<Info | null>(null)
export const loadInfo = async () => { info.value = await wikiGet<Info>('') }

export { useLoad } from '@/site/load'

export function show(value: number, unit: Unit): string {
  return unit === 'MINUTES' ? formatSpan(value * 60) : unit === 'SECONDS' ? formatSpan(value) : formatNumber(value)
}
export const title = (text?: string) => { document.title = text ? `${text} – Leitstelle-Live Wiki` : 'Leitstelle-Live Wiki' }
