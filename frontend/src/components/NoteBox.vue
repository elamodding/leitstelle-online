<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import type { NoteKind } from '@/lib/types'

/** Eigene Notiz an einer Wache, einem Fahrzeug oder einem Einsatz. */
const props = defineProps<{ kind: NoteKind; id: number }>()
const game = useGame()
const saved = computed(() => game.noteOf(props.kind, props.id))
const text = ref('')
const editing = ref(false)
const busy = ref(false)
watch([() => props.kind, () => props.id, saved], () => editing.value || (text.value = saved.value), { immediate: true })
watch([() => props.kind, () => props.id], () => {
  editing.value = false
  text.value = saved.value
})

function edit() {
  text.value = saved.value
  editing.value = true
}
async function save() {
  busy.value = true
  const ok = await game.writeNote(props.kind, props.id, text.value)
  busy.value = false
  if (ok) editing.value = false
}
</script>

<template>
  <div v-if="!viewedPlayer" class="note">
    <template v-if="!editing">
      <p v-if="saved">{{ saved }}</p>
      <button type="button" class="link" @click="edit">{{ saved ? 'Notiz ändern' : 'Notiz schreiben' }}</button>
    </template>
    <form v-else @submit.prevent="save">
      <textarea v-model="text" class="input" rows="3" maxlength="500" aria-label="Notiz" placeholder="Nur du siehst diese Notiz." />
      <div>
        <button class="btn btn-small btn-primary" :disabled="busy || text.trim() === saved">Speichern</button>
        <button type="button" class="btn btn-small" @click="editing = false">Abbrechen</button>
      </div>
    </form>
  </div>
</template>

<style scoped>
.note { display: grid; justify-items: start; gap: 4px; }
p { margin: 0; padding: 7px 10px; border-left: 3px solid var(--fms-3); background: var(--surface-3); white-space: pre-wrap; overflow-wrap: anywhere; }
form { display: grid; gap: 6px; width: 100%; }
textarea { width: 100%; resize: vertical; }
form div { display: flex; gap: 6px; }
.link { font-size: 13px; }
</style>
