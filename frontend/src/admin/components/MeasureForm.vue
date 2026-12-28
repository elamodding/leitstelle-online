<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { fromLocalInput, toLocalInput } from '../dates'
import { MEASURE_LABEL } from '../labels'
import { useAdmin } from '../store'
import type { MeasureRequest } from '../types'
import QuickTimes from './QuickTimes.vue'

/** Maßnahme gegen einen Spieler. `resolves` schließt damit eine Meldung ab, dann ist auch „keine“ möglich. `message`: was sich dabei löschen lässt. `none`: Es gibt kein Spielkonto, also auch keine Maßnahme. */
const props = defineProps<{ apply: (request: MeasureRequest) => Promise<unknown>; resolves?: boolean; message?: string; none?: boolean }>()
const emit = defineEmits<{ done: [] }>()
const admin = useAdmin()
const DAY = 86_400_000
const inDays = (days: number) => toLocalInput(new Date(Date.now() + days * DAY).toISOString())
const form = reactive({ measure: (props.resolves ? 'NONE' : 'WARN') as MeasureRequest['measure'], delete: false, until: inDays(1), reason: '' })
const busy = ref(false)
const choices = computed(() => (Object.keys(MEASURE_LABEL) as MeasureRequest['measure'][]).filter((m) => m !== 'NONE' || props.resolves))
const timed = computed(() => form.measure === 'MUTE' || form.measure === 'BAN')

async function submit() {
  busy.value = true
  const done = await admin.run(props.resolves ? 'Meldung erledigt' : 'Maßnahme verhängt', () => props.apply({
    delete: form.delete, measure: form.measure, until: timed.value ? fromLocalInput(form.until) : undefined, reason: form.reason.trim(),
  }))
  busy.value = false
  if (!done) return
  form.reason = ''
  emit('done')
}
</script>

<template>
  <form class="measure" @submit.prevent="submit">
    <div v-if="!none" class="fields">
      <label class="field">Maßnahme
        <select v-model="form.measure" class="input"><option v-for="m in choices" :key="m" :value="m">{{ MEASURE_LABEL[m] }}</option></select>
      </label>
      <label v-if="timed" class="field">Bis (höchstens 30 Tage)
        <input v-model="form.until" class="input" type="datetime-local" :max="inDays(30)" required />
      </label>
      <label v-if="form.measure !== 'NONE'" class="field full">Begründung, der Spieler bekommt sie zu sehen
        <input v-model="form.reason" class="input" maxlength="300" required />
      </label>
    </div>
    <QuickTimes v-if="timed" v-model="form.until" :hours="[1, 24, 72, 168]" />
    <div class="actions">
      <label v-if="message" class="check"><input v-model="form.delete" type="checkbox" /> {{ message }} löschen</label>
      <button class="btn btn-primary" :disabled="busy">{{ resolves ? 'Meldung erledigen' : 'Maßnahme verhängen' }}</button>
    </div>
  </form>
</template>

<style scoped>
.measure { display: grid; gap: 10px; }
</style>
