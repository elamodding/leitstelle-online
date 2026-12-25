<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import { ORG_LABEL } from '../../content-labels'
import { useAdmin } from '../../store'
import type { CallsignScheme } from '../../types'
import { useUnsaved } from '../../unsaved'

/** Neben den Organisationen haben die Ortsverbände des Rettungsdienstes und die Hubschrauber eigene Muster. */
const GROUPS = { ...ORG_LABEL, seg: 'Ortsverband Rettungsdienst', air: 'Rettungshubschrauber', 'police-air': 'Polizeihubschrauber' }
type Group = keyof typeof GROUPS

const admin = useAdmin()
const schemes = ref<CallsignScheme[]>([])
const key = ref('')
const draft = ref<Partial<Record<Group, string>>>({})
const busy = ref(false)
const scheme = computed(() => schemes.value.find((s) => s.key === key.value))
const patterns = computed(() => ({ ...scheme.value?.patterns, ...draft.value }) as CallsignScheme['patterns'])
const changed = computed(() => Object.entries(draft.value).some(([org, p]) => p !== scheme.value?.patterns[org as Group]))
useUnsaved(() => changed.value)

const EXAMPLE: Record<string, string> = { ort: 'Musterstadt', wache: '3', kennung: '44', typ: 'LF 20', nr: '1' }
const example = (pattern: string) => pattern.replace(/\{(\w+)(?::(\d))?\}/g, (_, name: string, width?: string) => (EXAMPLE[name] ?? '?').padStart(Number(width ?? 0), '0'))

onMounted(async () => {
  schemes.value = await admin.attempt(adminApi.callsigns) ?? []
  key.value = schemes.value[0]?.key ?? ''
})
async function save() {
  busy.value = true
  const result = await admin.attempt(() => adminApi.saveCallsigns(key.value, patterns.value))
  busy.value = false
  if (!result) return
  schemes.value = result
  draft.value = {}
  admin.notify('Funkrufnamen gespeichert')
}
</script>

<template>
  <form v-if="scheme" class="box" @submit.prevent="save">
    <label class="field">Bundesland
      <select v-model="key" class="input" :disabled="changed" @change="draft = {}"><option v-for="s in schemes" :key="s.key" :value="s.key">{{ s.name }}</option></select>
    </label>
    <p class="muted">Platzhalter: <code>{ort}</code> Ort der Wache, <code>{wache}</code> Nummer der Wache, <code>{kennung}</code> Funkkennung des Typs, <code>{typ}</code> Kurzname, <code>{nr}</code> laufende Nummer. <code>{nr:2}</code> füllt auf zwei Stellen auf. Beim THW steht <code>{ov}</code> für den Ortsverband samt Nummer: Damit ist jeder Funkrufname im ganzen Spiel einmalig, eine laufende Nummer braucht es dann nicht. Änderungen gelten für neue Fahrzeuge.</p>
    <label v-for="(label, org) in GROUPS" :key="org" class="field">{{ label }}
      <input class="input" :value="patterns[org]" maxlength="80" required @input="draft = { ...draft, [org]: ($event.target as HTMLInputElement).value }" />
      <small>Beispiel: {{ example(patterns[org] ?? '') }}</small>
    </label>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !changed">Speichern</button>
      <button type="button" class="btn" :disabled="!changed" @click="draft = {}">Verwerfen</button>
    </div>
  </form>
</template>
