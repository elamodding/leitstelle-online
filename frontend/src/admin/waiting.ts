import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { playAlert } from '@/lib/sound'
import { adminApi } from './api'
import { useAdmin } from './store'

const ASK_MS = 20_000

/** Wie viel in der Moderation wartet. Neues meldet sich auf jeder Seite des Admin-Bereichs, auch im Titel des Browsertabs. */
export function useWaiting() {
  const admin = useAdmin()
  const open = ref(0)
  const title = document.title
  let latest: number | undefined
  let timer: ReturnType<typeof setTimeout> | undefined
  let closed = false

  async function ask() {
    clearTimeout(timer)
    if (admin.phase === 'ready' && admin.can('MODERATION')) {
      const now = await adminApi.waiting(latest).catch(() => undefined)
      if (closed) return
      if (now) {
        open.value = now.open
        latest = now.latest
        if (now.fresh.length) {
          now.fresh.slice(0, 3).reverse().forEach((item) => admin.notify(item.text))
          if (now.fresh.length > 3) admin.notify(`und ${now.fresh.length - 3} weitere in der Moderation`)
          playAlert()
        }
      }
    }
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
  return { open, ask }
}
