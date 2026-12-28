import { onScopeDispose, ref, watch } from 'vue'
import { holdWhile } from './router'

/** Entwurf, der ein Neuladen übersteht, etwa wenn man sich erst anmelden muss. */
export function useDraft(key: string) {
  const name = `forum-entwurf:${key}`
  const text = ref(read(name))
  watch(text, (value) => {
    try {
      if (value.trim()) localStorage.setItem(name, value)
      else localStorage.removeItem(name)
    } catch { /* Ohne Speicher gibt es eben keinen Entwurf. */ }
  })
  return { text, clear: () => { text.value = '' } }
}
function read(name: string): string {
  try { return localStorage.getItem(name) ?? '' } catch { return '' }
}

/** Fragt nach, bevor eine nicht gespeicherte Änderung verloren geht. */
export function useHold(dirty: () => boolean) {
  const leave = (event: BeforeUnloadEvent) => { if (dirty()) event.preventDefault() }
  const release = holdWhile(() => !dirty() || confirm('Deine Änderung ist noch nicht gespeichert. Trotzdem verlassen?'))
  addEventListener('beforeunload', leave)
  onScopeDispose(() => { release(); removeEventListener('beforeunload', leave) })
}
