import { onScopeDispose, ref, shallowRef, watch, type Ref, type WatchSource } from 'vue'
import { ApiError } from '@/lib/api'
import { api, info, reason } from './forum'

const EVERY_MS = 15_000

/**
 * Lädt eine Seite und hält sie aktuell: Der Server nennt eine Zahl, die mit jeder Änderung steigt. Erst wenn sie sich ändert, wird neu geladen.
 *
 * @param load  bekommt gesagt, ob die Seite gerade erst geöffnet wird
 * @param topic nur Änderungen an diesem Thema zählen
 */
export function usePage<T extends { version: number }>(source: WatchSource<unknown>, load: (first: boolean) => Promise<T>, topic?: () => number) {
  const data = shallowRef<T | null>(null) as Ref<T | null>
  const problem = ref<{ status: number; text: string } | null>(null)
  let run = 0
  async function reload() {
    const mine = ++run
    try {
      const fresh = await load(!data.value)
      if (mine === run) { data.value = fresh; problem.value = null }
    } catch (error) {
      // Ein kurzer Aussetzer beim Auffrischen lässt das Gezeigte stehen.
      if (mine === run && (!data.value || (error instanceof ApiError && error.status > 0 && error.status < 500))) {
        data.value = null
        problem.value = { status: error instanceof ApiError ? error.status : 0, text: reason(error) }
      }
    }
  }
  watch(source, () => { data.value = null; problem.value = null; void reload() }, { immediate: true })
  watch(() => info.value?.me?.id, () => void reload())

  async function look() {
    if (document.hidden || !data.value) return
    const known = data.value.version
    const { version } = await api<{ version: number }>('GET', `/version${topic ? `?topic=${topic()}` : ''}`).catch(() => ({ version: known }))
    if (data.value?.version === known && version !== known) await reload()
  }
  const timer = setInterval(() => void look(), EVERY_MS)
  const seen = () => void look()
  document.addEventListener('visibilitychange', seen)
  onScopeDispose(() => { run++; clearInterval(timer); document.removeEventListener('visibilitychange', seen) })
  return { data, problem, reload }
}
