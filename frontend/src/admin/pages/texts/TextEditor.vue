<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { adminApi } from '../../api'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import type { TextList } from '../../types'
import { useUnsaved } from '../../unsaved'

const admin = useAdmin()
const lists = ref<TextList[]>([])
const key = ref('')
const text = ref('')
const busy = ref(false)
const list = computed(() => lists.value.find((l) => l.key === key.value))
/** Antwortvorlagen haben mehrere Zeilen, dort trennt eine Zeile aus drei Strichen die Einträge. */
const separator = computed(() => ((list.value?.maxLength ?? 0) > 300 ? '\n---\n' : '\n'))
const original = computed(() => list.value?.values.join(separator.value) ?? '')
watch([key, original], () => (text.value = original.value))
useUnsaved(() => text.value !== original.value)

onMounted(async () => {
  lists.value = await admin.attempt(adminApi.texts) ?? []
  key.value = lists.value[0]?.key ?? ''
})
async function save() {
  busy.value = true
  const result = await admin.attempt(() => adminApi.saveTexts(key.value, text.value.split(separator.value)))
  busy.value = false
  if (!result) return
  lists.value = result
  admin.notify('Texte gespeichert')
}
</script>

<template>
  <form v-if="list" class="box" @submit.prevent="save">
    <label class="field">Bereich
      <select v-model="key" class="input" :disabled="text !== original"><option v-for="l in lists" :key="l.key" :value="l.key">{{ l.label }}</option></select>
    </label>
    <p class="muted">
      {{ separator === '\n' ? 'Ein Eintrag je Zeile.' : 'Zwischen zwei Einträgen steht eine eigene Zeile mit drei Strichen (---).' }}
      Höchstens {{ list.maxLength }} Zeichen je Eintrag.
      <template v-if="list.placeholder">Jeder Eintrag braucht den Platzhalter <code>{{ list.placeholder }}</code>.</template>
      <template v-if="key.startsWith('texts.radio')">Bei mehreren Einträgen wählt das Spiel zufällig.</template>
    </p>
    <RightBox right="CONTENT_TEXTS">
    <label class="field">{{ list.label }} <textarea v-model="text" class="input" rows="16" /></label>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || text === original">Speichern</button>
      <button type="button" class="btn" :disabled="text === original" @click="text = original">Verwerfen</button>
    </div>
    </RightBox>
  </form>
</template>
