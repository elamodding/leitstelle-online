<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import { useUnsaved } from '../../unsaved'

/** Gesperrte Wörter. Eigene Komponente, damit Verworfenes beim Wechsel des Reiters auch wirklich weg ist. */
const admin = useAdmin()
const text = ref('')
const saved = ref('')
useUnsaved(() => text.value !== saved.value)

function show(list: string[]) {
  saved.value = list.join('\n')
  text.value = saved.value
}
onMounted(async () => {
  const list = await admin.attempt(adminApi.words)
  if (list) show(list)
})
async function save() {
  const list = await admin.attempt(() => adminApi.saveWords(text.value.split('\n')))
  if (!list) return
  show(list)
  admin.notify('Wortfilter gespeichert')
}
</script>

<template>
  <form class="box" @submit.prevent="save">
    <RightBox right="MODERATION_WORDS">
    <p>Ein Eintrag je Zeile. Ohne Stern zählt nur das ganze Wort, <code>wort*</code> trifft auch Wörter, die so beginnen, <code>*wort*</code> jedes Vorkommen. Groß und klein ist egal.</p>
    <p class="muted">Im Chat und in Rückmeldungen erscheinen Sterne. Namen und Verbundstexte mit einem solchen Wort lehnt das Spiel ab.</p>
    <label class="field">Gesperrte Wörter <textarea v-model="text" class="input" rows="14" /></label>
    <div class="actions"><button class="btn btn-primary" :disabled="text === saved">Speichern</button></div>
    </RightBox>
  </form>
</template>
