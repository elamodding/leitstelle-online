<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { adminApi } from '../../api'
import { FOREVER, fromLocalInput, isForever, toLocalInput } from '../../dates'
import { useAdmin } from '../../store'
import type { Account, Restrictions } from '../../types'

/** Der Server ersetzt alle fünf Felder, deshalb schickt das Formular immer alle mit. */
const props = defineProps<{ account: Account; self: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const busy = ref(false)
const form = reactive({ ban: 'none' as 'none' | 'until' | 'forever', bannedUntil: '', banReason: '', mutedUntil: '', premiumUntil: '', notes: '' })

watch(() => {
  const a = props.account
  return JSON.stringify([a.bannedUntil, a.banReason, a.mutedUntil, a.premiumUntil, a.notes])
}, () => {
  const a = props.account
  form.ban = !a.bannedUntil ? 'none' : isForever(a.bannedUntil) ? 'forever' : 'until'
  form.bannedUntil = form.ban === 'until' ? toLocalInput(a.bannedUntil) : ''
  form.banReason = a.banReason ?? ''
  form.mutedUntil = toLocalInput(a.mutedUntil)
  form.premiumUntil = toLocalInput(a.premiumUntil)
  form.notes = a.notes
}, { immediate: true })

/** Stand, den das Formular zeigt. Ändert ihn inzwischen jemand anders, lehnt der Server das Speichern ab. */
const shown = computed<Restrictions>(() => {
  const { bannedUntil, banReason, mutedUntil, premiumUntil, notes } = props.account
  return { bannedUntil, banReason, mutedUntil, premiumUntil, notes }
})
const valid = computed(() => form.ban !== 'until' || form.bannedUntil !== '')

async function save() {
  if (!valid.value) return
  const a = props.account
  const body = {
    bannedUntil: form.ban === 'forever' ? FOREVER : form.ban === 'until' ? fromLocalInput(form.bannedUntil, a.bannedUntil) : undefined,
    banReason: form.ban === 'none' ? undefined : form.banReason.trim() || undefined,
    mutedUntil: fromLocalInput(form.mutedUntil, a.mutedUntil),
    premiumUntil: fromLocalInput(form.premiumUntil, a.premiumUntil),
    notes: form.notes,
    before: shown.value,
  }
  busy.value = true
  if (await admin.run('Konto gespeichert', () => adminApi.saveAccount(a.id, body))) emit('changed')
  busy.value = false
}
</script>

<template>
  <form class="box" @submit.prevent="save">
    <h2>Sperre, Stummschaltung, Notizen</h2>
    <div class="fields">
      <label class="field">Sperre
        <select v-model="form.ban" class="input" :disabled="self">
          <option value="none">Keine</option><option value="until">Befristet</option><option value="forever">Dauerhaft</option>
        </select>
      </label>
      <label v-if="form.ban === 'until'" class="field">Gesperrt bis <input v-model="form.bannedUntil" class="input" type="datetime-local" required /></label>
      <label v-if="form.ban !== 'none'" class="field full">Sperrgrund <input v-model="form.banReason" class="input" maxlength="300" /></label>
      <label class="field">Stumm bis <input v-model="form.mutedUntil" class="input" type="datetime-local" /></label>
      <label class="field">Premium bis <input v-model="form.premiumUntil" class="input" type="datetime-local" /></label>
      <label class="field full">Notizen <textarea v-model="form.notes" class="input" maxlength="5000" rows="4" /></label>
    </div>
    <div class="actions"><button class="btn btn-primary" :disabled="busy || !valid">Speichern</button></div>
  </form>
</template>
