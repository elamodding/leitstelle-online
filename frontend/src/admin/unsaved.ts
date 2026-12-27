import { onBeforeUnmount, watch } from 'vue'
import { useAdmin } from './store'

/** Meldet der Oberfläche, ob das Formular ungespeicherte Änderungen hat. Vor dem Verlassen fragt sie dann nach, außer für Einträge derselben Seite, die mit `inside` beginnen. */
export function useUnsaved(changed: () => boolean, inside?: string) {
  const admin = useAdmin()
  watch(changed, (value) => (admin.unsaved = value && { inside }), { flush: 'sync' })
  onBeforeUnmount(() => (admin.unsaved = false))
}
