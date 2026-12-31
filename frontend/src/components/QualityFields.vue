<script setup lang="ts">
import { computed, ref } from 'vue'
import { startLagTest, TEST_S } from '@/lib/lagTest'
import { motionOn } from '@/lib/motion'
import { automatic, chosenQuality, nameOf, QUALITIES, setAutomatic, setQuality, testDevice, testing } from '@/lib/quality'

const emit = defineEmits<{ close: [] }>()
/** Grafik je Gerät, mit einer Messung, die sagt, was dafür passt. */
const result = ref<Awaited<ReturnType<typeof testDevice>>>()
const failed = ref(false)
/** Gemessen wird beim Spielen, dafür geht das Fenster zu. */
function searchLag() {
  emit('close')
  void startLagTest()
}
async function test() {
  failed.value = false
  result.value = await testDevice()
  failed.value = !result.value
}
const verdict = computed(() => {
  const r = result.value
  return r && `${motionOn() ? 'Mit voller Grafik' : 'Mit voller Grafik, aber ohne Animationen,'} schafft dieses Gerät ${r.fps} Bilder je Sekunde. Empfohlen: „${nameOf(r.quality)}“.`
})
</script>

<template>
  <fieldset class="quality" :disabled="testing">
    <legend>Grafik</legend>
    <label class="choice" :class="{ on: automatic }">
      <input type="radio" name="quality" :checked="automatic" @change="setAutomatic" />
      <span>Automatisch<small class="muted">Das Spiel wählt nach deinem Gerät und schaltet herunter, sobald es ruckelt. Läuft es länger flüssig, geht es wieder hinauf.<template v-if="automatic"> Gerade: „{{ nameOf(chosenQuality) }}“.</template></small></span>
    </label>
    <label v-for="q in QUALITIES" :key="q.key" class="choice" :class="{ on: !automatic && chosenQuality === q.key }">
      <input type="radio" name="quality" :checked="!automatic && chosenQuality === q.key" @change="setQuality(q.key)" />
      <span>{{ q.name }} <strong v-if="result?.quality === q.key" class="best">Empfohlen</strong><small class="muted">{{ q.text }}</small></span>
    </label>
    <div class="test">
      <button type="button" class="btn btn-small" @click="test">{{ testing ? 'Wird gemessen …' : 'Was passt zu meinem Gerät?' }}</button>
      <button v-if="result && result.quality !== chosenQuality" type="button" class="btn btn-small btn-primary" @click="setQuality(result.quality)">Empfehlung übernehmen</button>
    </div>
    <p role="status" class="muted">{{ testing ? 'Einen Moment, bitte nichts anklicken.' : failed ? 'Das hat nicht geklappt. Lass das Spiel dabei im Vordergrund.' : verdict ?? 'Ruckelt das Spiel, hilft eine kleinere Stufe. Am Spiel selbst ändert sich nichts.' }}</p>
    <div class="test lag">
      <button type="button" class="btn btn-small" @click="searchLag">Ruckeln messen</button>
      <span class="muted">Ruckelt es trotzdem? Spiel {{ TEST_S }} Sekunden weiter, danach sagt dir das Spiel, woran es liegt.</span>
    </div>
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
.lag { align-items: center; padding-top: 8px; border-top: 1px solid var(--line); }
.lag span { flex: 1 1 220px; }
p { margin: 0; }
</style>
