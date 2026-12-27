<script setup lang="ts">
import { computed, ref } from 'vue'
import { nameOf, QUALITIES, quality, setQuality, testDevice } from '@/lib/quality'

/** Grafik je Gerät, mit einer Messung, die sagt, was dafür passt. */
const testing = ref(false)
const result = ref<Awaited<ReturnType<typeof testDevice>>>()
const failed = ref(false)
async function test() {
  testing.value = true
  failed.value = false
  result.value = await testDevice()
  failed.value = !result.value
  testing.value = false
}
const verdict = computed(() => {
  const r = result.value
  return r && `Mit voller Grafik schafft dieses Gerät ${r.fps} Bilder je Sekunde. Empfohlen: „${nameOf(r.quality)}“.`
})
</script>

<template>
  <fieldset class="quality" :disabled="testing">
    <legend>Grafik (nur auf diesem Gerät)</legend>
    <label v-for="q in QUALITIES" :key="q.key" class="choice" :class="{ on: quality === q.key }">
      <input type="radio" name="quality" :checked="quality === q.key" @change="setQuality(q.key)" />
      <span>{{ q.name }} <strong v-if="result?.quality === q.key" class="best">Empfohlen</strong><small class="muted">{{ q.text }}</small></span>
    </label>
    <div class="test">
      <button type="button" class="btn btn-small" @click="test">{{ testing ? 'Wird gemessen …' : 'Was passt zu meinem Gerät?' }}</button>
      <button v-if="result && result.quality !== quality" type="button" class="btn btn-small btn-primary" @click="setQuality(result.quality)">Empfehlung übernehmen</button>
    </div>
    <p role="status" class="muted">{{ testing ? 'Einen Moment, bitte nichts anklicken.' : failed ? 'Das hat nicht geklappt. Lass das Spiel dabei im Vordergrund.' : verdict ?? 'Ruckelt das Spiel, hilft eine kleinere Stufe. Am Spiel selbst ändert sich nichts.' }}</p>
  </fieldset>
</template>

<style scoped>
.quality { display: grid; gap: 8px; min-width: 0; margin: 0; padding: 12px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 6px; font-weight: 600; }
.choice { display: flex; align-items: flex-start; gap: 8px; padding: 6px 8px; border-radius: var(--radius); cursor: pointer; }
.choice.on { background: var(--surface-3); }
.choice input { margin-top: 3px; }
.choice small { display: block; }
.best { margin-left: 4px; color: #6fcf7c; font-size: 13px; }
.test { display: flex; flex-wrap: wrap; gap: 6px; }
p { margin: 0; }
</style>
