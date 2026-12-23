<script setup lang="ts">
import { computed, ref } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { ResetPart } from '../../types'

/** Löscht ausgewählte Teile des Spielstands. Was ein anderer gewählter Teil mitnimmt, ist fest angehakt. */
const props = defineProps<{ parts: ResetPart[]; available: boolean; busy: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const WORD = 'LÖSCHEN'
const admin = useAdmin()
const chosen = ref<string[]>([])
const included = computed(() => new Set(props.parts.filter((p) => chosen.value.includes(p.key)).flatMap((p) => p.includes)))
const selected = computed(() => props.parts.filter((p) => chosen.value.includes(p.key) || included.value.has(p.key)))
const all = computed(() => selected.value.length === props.parts.length)
const text = computed(() => `Endgültig gelöscht wird: ${selected.value.map((p) => p.label).join('; ')}. Das Spiel ist dabei kurz nicht erreichbar, danach melden sich alle neu an.${
  selected.value.some((p) => p.key === 'team') ? ' Auch dein eigenes Konto verschwindet. Ein neues legst du auf dem Server mit „leitstelle-live create-admin“ an.' : ''} Vorher entsteht ein Backup.`)

function toggle(key: string) {
  chosen.value = chosen.value.includes(key) ? chosen.value.filter((k) => k !== key) : [...chosen.value, key]
}
async function start() {
  if (await admin.run('Hard-Reset beauftragt', () => adminApi.hardReset(selected.value.map((p) => p.key), WORD))) {
    chosen.value = []
    emit('changed')
  }
}
</script>

<template>
  <section class="box">
    <h2>Hard-Reset</h2>
    <p class="muted">Wähle aus, was gelöscht werden soll. Straßendaten und Adressen bleiben immer erhalten.</p>
    <fieldset :disabled="!available || busy">
      <legend>Löschen</legend>
      <label class="check"><input type="checkbox" :checked="all" @change="chosen = all ? [] : parts.map((p) => p.key)" /> <strong>Wirklich alles</strong></label>
      <label v-for="part in parts" :key="part.key" class="check">
        <input type="checkbox" :checked="chosen.includes(part.key) || included.has(part.key)" :disabled="included.has(part.key)" @change="toggle(part.key)" />
        {{ part.label }} <span v-if="included.has(part.key)" class="muted">(gehört zu deiner Auswahl)</span>
      </label>
    </fieldset>
    <div class="actions">
      <ConfirmButton title="Endgültig löschen" :text="text" :word="WORD" :disabled="!available || busy || !selected.length" @confirm="start">Auswahl löschen …</ConfirmButton>
      <span v-if="!available" class="muted">Auf diesem Server fehlt der Dienst für Aufträge. Nutze dort „leitstelle-live reset“.</span>
    </div>
  </section>
</template>

<style scoped>
fieldset { display: grid; gap: 8px; margin: 10px 0; padding: 0; border: 0; }
legend { position: absolute; clip-path: inset(50%); }
</style>
