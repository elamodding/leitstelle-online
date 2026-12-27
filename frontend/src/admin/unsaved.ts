import { onBeforeUnmount, watch } from 'vue'
import { useAdmin } from './store'

/** Offene Formulare mit Änderungen. Auf einer Seite können es mehrere sein. */
const open = new Map<symbol, string | undefined>()

/** Meldet der Oberfläche, ob das Formular ungespeicherte Änderungen hat. Vor dem Verlassen fragt sie dann nach, außer für Einträge derselben Seite unter `inside`. */
export function useUnsaved(changed: () => boolean, inside?: string) {
  const admin = useAdmin()
  const form = Symbol()
  function report(value: boolean) {
    if (value) open.set(form, inside)
    else open.delete(form)
    const scopes = [...open.values()]
    admin.unsaved = scopes.length > 0 && { inside: scopes.every((s) => s === scopes[0]) ? scopes[0] : undefined }
  }
  watch(changed, report, { flush: 'sync' })
  onBeforeUnmount(() => report(false))
}
