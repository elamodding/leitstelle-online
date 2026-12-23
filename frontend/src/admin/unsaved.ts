import { onBeforeUnmount, watch } from 'vue'
import { useAdmin } from './store'

/** Meldet der Oberfläche, ob das Formular ungespeicherte Änderungen hat. Vor dem Verlassen fragt sie dann nach. */
export function useUnsaved(changed: () => boolean) {
  const admin = useAdmin()
  watch(changed, (value) => (admin.unsaved = value), { flush: 'sync' })
  onBeforeUnmount(() => (admin.unsaved = false))
}
