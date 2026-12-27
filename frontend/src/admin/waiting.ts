import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { playAlert } from '@/lib/sound'
import { adminApi } from './api'
import { useAdmin } from './store'
import type { AdminTask } from './types'

const ASK_MS = 20_000

/** Was auf das Team wartet. Neues in der Moderation meldet sich auf jeder Seite des Admin-Bereichs, die Summe steht auch im Titel des Browsertabs. */
export function useWaiting() {
  const admin = useAdmin()
  const tasks = ref<AdminTask[]>([])
  const open = computed(() => tasks.value.filter((t) => t.badge).reduce((sum, t) => sum + t.count, 0))
  const title = document.title
  let latest: number | undefined
  let timer: ReturnType<typeof setTimeout> | undefined
  let closed = false

  async function ask() {
    clearTimeout(timer)
    if (admin.phase === 'ready') {
      const [list, news] = await Promise.all([adminApi.tasks().catch(() => undefined),
        admin.can('MODERATION') ? adminApi.waiting(latest).catch(() => undefined) : undefined])
      if (closed) return
      if (list) tasks.value = list
      if (news) {
        latest = news.latest
        if (news.fresh.length) {
          news.fresh.slice(0, 3).reverse().forEach((item) => admin.notify(item.text))
          if (news.fresh.length > 3) admin.notify(`und ${news.fresh.length - 3} weitere in der Moderation`)
          playAlert()
        }
      }
    }
    clearTimeout(timer)
    if (!closed) timer = setTimeout(ask, ASK_MS)
  }
  watch(open, (count) => (document.title = count ? `(${count}) ${title}` : title))
  // Nach einer Entscheidung oder dem Wechsel der Seite soll die Zahl gleich stimmen.
  watch([() => admin.phase, () => admin.page], ask)
  onMounted(ask)
  onBeforeUnmount(() => {
    closed = true
    clearTimeout(timer)
    document.title = title
  })
  return { tasks, open, ask }
}
