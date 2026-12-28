import { onScopeDispose, ref, shallowRef, watch, type Ref, type WatchSource } from 'vue'
import { ApiError, request } from '@/lib/api'
import { formatNumber, formatSpan } from '@/lib/format'
import type { Info, Unit } from './types'

export const wikiGet = <T>(path: string) => request<T>('GET', `/api/v1/wiki${path}`)
export const info = shallowRef<Info | null>(null)
export const loadInfo = async () => { info.value = await wikiGet<Info>('') }

/** Lädt bei jedem Wechsel der Quelle neu. Das Alte bleibt stehen, bis das Neue da ist, sonst flackern die Filter. */
export function useLoad<T>(source: WatchSource<unknown>, load: () => Promise<T>) {
  const data = shallowRef<T | null>(null) as Ref<T | null>
  const problem = ref<{ status: number; text: string } | null>(null)
  let run = 0
  async function reload() {
    const mine = ++run
    try {
      const fresh = await load()
      if (mine === run) { data.value = fresh; problem.value = null }
    } catch (error) {
      if (mine === run) { data.value = null; problem.value = { status: error instanceof ApiError ? error.status : 0, text: error instanceof Error ? error.message : 'Das hat nicht geklappt.' } }
    }
  }
  watch(source, () => void reload(), { immediate: true })
  onScopeDispose(() => { run++ })
  return { data, problem, reload }
}

export function show(value: number, unit: Unit): string {
  return unit === 'MINUTES' ? formatSpan(value * 60) : unit === 'SECONDS' ? formatSpan(value) : formatNumber(value)
}
export const title = (text?: string) => { document.title = text ? `${text} – Leitstelle-Live Wiki` : 'Leitstelle-Live Wiki' }
