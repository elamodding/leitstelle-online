import { ref, watch } from 'vue'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { Account, Restrictions } from '../../types'

/** Übernimmt neue Werte vom Server, solange im Formular nichts geändert ist. Sonst ginge die Eingabe beim Aktualisieren verloren. */
export function followServer<T extends object>(form: T, stored: () => T) {
  watch(() => JSON.stringify(stored()), (_, before) => {
    if (JSON.stringify(form) === before) Object.assign(form, stored())
  })
}

/**
 * Ändert Sperre, Stummschaltung oder Notizen. Der Server ersetzt alle Felder, deshalb gehen die übrigen unverändert mit.
 * `before` ist der gezeigte Stand: Hat ihn inzwischen jemand anders geändert, lehnt der Server das Speichern ab.
 */
export function useRestrictions(account: () => Account, changed: () => void) {
  const admin = useAdmin()
  const busy = ref(false)
  async function save(success: string, change: Partial<Restrictions>): Promise<boolean> {
    const { id, bannedUntil, banReason, mutedUntil, notes } = account()
    const before = { bannedUntil, banReason, mutedUntil, notes }
    busy.value = true
    const done = await admin.run(success, () => adminApi.saveAccount(id, { ...before, ...change, before }))
    busy.value = false
    if (done) changed()
    return done
  }
  return { busy, save }
}
