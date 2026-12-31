<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import MedalBadge from '@/components/MedalBadge.vue'
import { formatNumber } from '@/lib/format'
import { MEDAL_METRIC, METAL, SHAPE, SYMBOL } from '@/lib/medals'
import { ORG_NAMES } from '@/lib/orgs'
import type { Medal } from '@/lib/types'
import { adminApi } from '../api'
import SaveBar from '../components/SaveBar.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import MoreButton from '../components/MoreButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import RightBox from '../components/RightBox.vue'
import { fits, usePart } from '../lists'
import { useAdmin } from '../store'
import type { MedalOverview } from '../types'
import { useUnsaved } from '../unsaved'

const admin = useAdmin()
const MAX = 800
const data = ref<MedalOverview>()
const medals = ref<Medal[]>([])
const busy = ref(false)
const search = ref('')
const org = ref('')
const metal = ref('')
const way = ref<'' | 'auto' | 'manual'>('')
const unsaved = computed(() => !!data.value && JSON.stringify(medals.value) !== JSON.stringify(data.value.medals))
useUnsaved(() => unsaved.value)
const shown = computed(() => {
  return medals.value.filter((m) => fits(search.value, m.name, m.text) && (!org.value || m.org === org.value) && (!metal.value || m.metal === metal.value)
    && (!way.value || (way.value === 'manual') === (m.metric === 'MANUAL')))
})
const { part, rest, step, more } = usePart(() => shown.value, 40, () => [search.value, org.value, metal.value, way.value].join())

function show(result: MedalOverview | undefined) {
  if (!result) return
  data.value = result
  medals.value = JSON.parse(JSON.stringify(result.medals))
}
onMounted(async () => show(await admin.attempt(adminApi.medals)))
async function send(text: string, action: () => Promise<MedalOverview>) {
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (!result) return
  show(result)
  admin.notify(text)
}
function add() {
  search.value = org.value = metal.value = way.value = ''
  medals.value.unshift({ key: `eigene-${Date.now().toString(36)}`, name: '', text: '', metric: 'MISSIONS', target: 100, shape: 'STAR', metal: 'BRONZE', ribbon: '#e3121b', credits: 0, symbol: 'STAR', stripe: '#ffffff' })
}
/** Was zur neuen Bedingung nicht passt, fällt weg. */
function tidy(medal: Medal) {
  if (medal.metric !== 'MISSIONS') delete medal.words
  if (medal.metric !== 'MISSIONS' && medal.metric !== 'DUTY_DAYS') delete medal.org
}
const drop = (medal: Medal) => (medals.value = medals.value.filter((m) => m !== medal))
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <p v-if="data && !data.enabled" role="alert">Auszeichnungen sind zurzeit abgeschaltet. Einschalten kannst du sie unter „System“ bei den Funktionen.</p>
    <HelpNote>Das Spiel prüft alle zehn Minuten, wer ein Ziel erreicht hat, und verleiht die Auszeichnung mit den Credits. Verliehenes bleibt, auch wenn du das Ziel später änderst. Entfernst du eine Auszeichnung, verschwindet sie aus allen Profilen. Von Hand verleihen kannst du sie beim Spieler unter „Auszeichnungen“.</HelpNote>
    <form v-if="data" @submit.prevent="send('Auszeichnungen gespeichert', () => adminApi.saveMedals(medals))">
      <div class="filters">
        <input v-model="search" class="input" type="search" placeholder="Suchen" aria-label="Auszeichnungen durchsuchen" />
        <select v-model="org" class="input" aria-label="Organisation"><option value="">Alle Organisationen</option><option v-for="(name, key) in ORG_NAMES" :key="key" :value="key">{{ name }}</option></select>
        <select v-model="metal" class="input" aria-label="Metall"><option value="">Alle Metalle</option><option v-for="(m, key) in METAL" :key="key" :value="key">{{ m.name }}</option></select>
        <select v-model="way" class="input" aria-label="Vergabe"><option value="">Jede Vergabe</option><option value="auto">Von selbst</option><option value="manual">Nur von Hand</option></select>
        <button v-if="admin.can('BOOSTERS_EDIT')" type="button" class="btn" :disabled="medals.length >= MAX" @click="add">Auszeichnung hinzufügen</button>
        <span class="amount">{{ shown.length === medals.length ? medals.length : `${shown.length} von ${medals.length}` }} Auszeichnungen</span>
      </div>
      <details v-for="medal in part" :key="medal.key" class="box" :open="!medal.name || undefined">
        <summary><MedalBadge :medal="medal" :size="40" /><b>{{ medal.name || 'Neue Auszeichnung' }}</b><span class="muted">{{ MEDAL_METRIC[medal.metric] }}{{ medal.metric === 'MANUAL' ? '' : `: ${formatNumber(medal.target || 0)}` }}, {{ formatNumber(data.holders[medal.key] ?? 0) }} Spieler</span></summary>
        <RightBox right="BOOSTERS_EDIT" quiet>
        <div class="fields">
          <label class="field">Name <input v-model="medal.name" class="input" maxlength="60" required /></label>
          <label class="field">Text <input v-model="medal.text" class="input" maxlength="200" /></label>
          <label class="field">Wofür <select v-model="medal.metric" class="input" @change="tidy(medal)"><option v-for="(name, key) in MEDAL_METRIC" :key="key" :value="key">{{ name }}</option></select></label>
          <label v-if="medal.metric === 'MISSIONS' || medal.metric === 'DUTY_DAYS'" class="field">Organisation
            <select class="input" :value="medal.org ?? ''" @change="medal.org = ($event.target as HTMLSelectElement).value as Medal['org'] || undefined"><option value="">alle</option><option v-for="(name, org) in ORG_NAMES" :key="org" :value="org">{{ name }}</option></select>
          </label>
          <label v-if="medal.metric === 'MISSIONS'" class="field">Nur Einsätze mit diesen Wörtern im Stichwort
            <input class="input" maxlength="500" placeholder="alle Einsätze" :value="medal.words ?? ''" @change="medal.words = ($event.target as HTMLInputElement).value.trim() || undefined" />
            <small class="muted">Mit Komma getrennt. „bahn“ findet Wörter, die so beginnen, „*bahn“ auch mitten im Wort, „=eis“ nur das ganze Wort.</small>
          </label>
          <label v-if="medal.metric !== 'MANUAL'" class="field">Ab <input v-model.number="medal.target" class="input" type="number" min="1" max="1000000000000" required /></label>
          <label class="field">Credits <input v-model.number="medal.credits" class="input" type="number" min="0" max="100000000" required /></label>
          <label class="field">Form <select v-model="medal.shape" class="input"><option v-for="(s, key) in SHAPE" :key="key" :value="key">{{ s.name }}</option></select></label>
          <label class="field">Metall <select v-model="medal.metal" class="input"><option v-for="(m, key) in METAL" :key="key" :value="key">{{ m.name }}</option></select></label>
          <label class="field">Bild in der Mitte <select v-model="medal.symbol" class="input"><option :value="undefined">Kreuz im Kreis</option><option v-for="(s, key) in SYMBOL" :key="key" :value="key">{{ s.name }}</option></select></label>
          <label class="field">Farbe des Bands <input v-model="medal.ribbon" class="input" type="color" /></label>
          <label class="field">Farbe der Streifen <input class="input" type="color" :value="medal.stripe ?? '#ffffff'" @input="medal.stripe = ($event.target as HTMLInputElement).value" /></label>
        </div>
        <div class="actions"><button type="button" class="btn btn-small" :disabled="medals.length < 2" @click="drop(medal)">Auszeichnung entfernen</button></div>
        </RightBox>
      </details>
      <p v-if="!shown.length" class="empty">Keine passt dazu.</p>
      <MoreButton :rest="rest" :step="step" @more="more" />
      <RightBox right="BOOSTERS_EDIT">
      <SaveBar :changed="unsaved" :busy="busy" :problem="medals.some((m) => !m.name.trim()) ? 'Eine Auszeichnung hat noch keinen Namen.' : ''" @discard="show(data)">
        <ConfirmButton title="Zurücksetzen" text="Alle Auszeichnungen des Spiels wiederherstellen? Eigene verschwinden aus den Profilen." :disabled="busy" @confirm="send('Auszeichnungen zurückgesetzt', adminApi.resetMedals)">Auf Vorgabe zurücksetzen</ConfirmButton>
      </SaveBar>
      </RightBox>
    </form>
  </section>
</template>

<style scoped>
form { display: grid; gap: 10px; }
summary { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 12px; cursor: pointer; }
.fields { margin-top: 12px; }
</style>
