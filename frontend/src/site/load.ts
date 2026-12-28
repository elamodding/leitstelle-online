import { onScopeDispose, ref, shallowRef, watch, type Ref, type WatchSource } from 'vue'
import { ApiError } from '@/lib/api'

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
