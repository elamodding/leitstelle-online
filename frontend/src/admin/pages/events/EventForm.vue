<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import type { GameEvent } from '@/lib/types'
import { adminApi } from '../../api'
import AreaMap from '../../components/AreaMap.vue'
import PageTitle from '../../components/PageTitle.vue'
import RightBox from '../../components/RightBox.vue'
import { ORG_LABEL } from '../../content-labels'
import { fromLocalInput, toLocalInput } from '../../dates'
import { THEME_LABEL } from '../../labels'
import { useAdmin } from '../../store'
import type { EventTemplate, Position } from '../../types'

const props = defineProps<{ event?: GameEvent; templates: EventTemplate[] }>()
const emit = defineEmits<{ saved: [] }>()
const admin = useAdmin()
const DAY = 86_400_000
const e = props.event
const form = reactive({
  name: e?.name ?? '', description: e?.description ?? '', theme: e?.theme ?? 'NONE',
  start: toLocalInput(e?.startAt ?? new Date().toISOString()),
  end: toLocalInput(e?.endAt ?? new Date(Date.now() + 2 * DAY).toISOString()),
  creditsPercent: e?.creditsPercent ?? 0, discountPercent: e?.discountPercent ?? 0, ratePercent: e?.ratePercent ?? 0,
  announced: e?.announced ?? true,
  templates: [...(e?.templates ?? [])], templateFactor: e?.templateFactor ?? 5,
  regional: !!e?.area, area: [...(e?.area ?? [])] as Position[], goal: e?.goal ?? 0, rewardCredits: e?.rewardCredits ?? 0,
})
const busy = ref(false)
const search = ref('')
watch(form, () => (admin.unsaved = true), { deep: true })
onBeforeUnmount(() => (admin.unsaved = false))

const groups = computed(() => {
  const wanted = search.value.trim().toLowerCase()
  const result = new Map<string, EventTemplate[]>()
  for (const t of props.templates) {
    if (wanted && !t.keyword.toLowerCase().includes(wanted)) continue
    const group = t.season ? `Saison: ${t.season}` : ORG_LABEL[t.org]
    result.set(group, [...(result.get(group) ?? []), t])
  }
  return [...result]
})
const isWhole = (list: EventTemplate[]) => list.every((t) => form.templates.includes(t.key))
function toggleGroup(list: EventTemplate[]) {
  const keys = list.map((t) => t.key)
  form.templates = isWhole(list) ? form.templates.filter((k) => !keys.includes(k)) : [...new Set([...form.templates, ...keys])]
}

async function save() {
  busy.value = true
  const { start, end, regional, area, ...rest } = form
  const done = await admin.run('Event gespeichert', () => adminApi.saveEvent(e?.id ?? 0, {
    ...rest, startAt: fromLocalInput(start, e?.startAt) ?? '', endAt: fromLocalInput(end, e?.endAt) ?? '', area: regional ? area : undefined,
  }))
  busy.value = false
  if (!done) return
  admin.unsaved = false
  emit('saved')
}
</script>

<template>
  <form class="page" @submit.prevent="save">
    <div class="page-head">
      
      <PageTitle :title="event ? event.name : 'Neues Event'" />
    </div>
    <RightBox right="EVENTS_EDIT">
    <div class="box">
      <div class="fields">
        <label class="field">Name <input v-model="form.name" class="input" maxlength="60" required /></label>
        <label class="field">Beginn <input v-model="form.start" class="input" type="datetime-local" required /></label>
        <label class="field">Ende <input v-model="form.end" class="input" type="datetime-local" required /></label>
        <label class="field">Muster der Topbar
          <select v-model="form.theme" class="input"><option v-for="(label, key) in THEME_LABEL" :key="key" :value="key">{{ label }}</option></select>
        </label>
        <label class="field full">Beschreibung für die Spieler <textarea v-model="form.description" class="input" rows="3" maxlength="1000" /></label>
      </div>
      <label class="check"><input v-model="form.announced" type="checkbox" /> Schon vor dem Beginn auf der News-Website ankündigen</label>
    </div>
    <div class="boxes">
      <section class="box">
        <h2>Bonus</h2>
        <label class="field">Zuschlag auf Einsatzcredits in % <input v-model.number="form.creditsPercent" class="input" type="number" min="0" max="500" required /></label>
        <label class="field">Rabatt auf Gebäude, Erweiterungen und Fahrzeuge in % <input v-model.number="form.discountPercent" class="input" type="number" min="0" max="90" required /></label>
        <label class="field">Zusätzliche Einsätze in % <input v-model.number="form.ratePercent" class="input" type="number" min="0" max="400" required /></label>
      </section>
      <section class="box">
        <h2>Belohnung</h2>
        <label class="field">Ziel: abgeschlossene Einsätze je Spieler, 0 = keine Belohnung <input v-model.number="form.goal" class="input" type="number" min="0" max="100000" required /></label>
        <label v-if="form.goal" class="field">Credits für das erreichte Ziel <input v-model.number="form.rewardCredits" class="input" type="number" min="1" max="100000000" required /></label>
      </section>
    </div>
    <section class="box">
      <h2>Bevorzugte Einsätze</h2>
      <p class="muted">Saisonale Vorlagen kommen nur vor, solange ein Event sie auswählt oder ihr Feiertag läuft. {{ form.templates.length }} ausgewählt.</p>
      <div class="fields">
        <label class="field">Vorlagen durchsuchen <input v-model="search" class="input" type="search" @keydown.enter.prevent /></label>
        <label class="field">So viel häufiger als sonst <input v-model.number="form.templateFactor" class="input" type="number" min="1" max="50" required /></label>
      </div>
      <div class="templates">
        <details v-for="[group, list] in groups" :key="group" :open="!!search || list.some((t) => t.season)">
          <summary>{{ group }} <button type="button" class="btn btn-small" @click.prevent="toggleGroup(list)">{{ isWhole(list) ? 'Alle abwählen' : 'Alle wählen' }}</button></summary>
          <label v-for="t in list" :key="t.key" class="check"><input v-model="form.templates" type="checkbox" :value="t.key" /> {{ t.keyword }}</label>
        </details>
      </div>
    </section>
    <section class="box">
      <h2>Gebiet</h2>
      <label class="check"><input v-model="form.regional" type="checkbox" /> Nur in einem Gebiet, zum Beispiel für eine Unwetterlage</label>
      <p class="muted">Zusätzliche und bevorzugte Einsätze bekommen dann nur Wachen im Gebiet. Zuschlag, Rabatt und Belohnung gelten überall.</p>
      <AreaMap v-if="form.regional" v-model="form.area" />
    </section>
    </RightBox>
    <div class="actions">
      <button v-if="admin.can('EVENTS_EDIT')" class="btn btn-primary" :disabled="busy || (form.regional && form.area.length < 3)">Event speichern</button>
      <button type="button" class="btn" @click="admin.go('events')">{{ admin.can('EVENTS_EDIT') ? 'Abbrechen' : 'Zurück' }}</button>
    </div>
  </form>
</template>

<style scoped>
.templates { display: grid; gap: 8px; align-items: start; grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr)); }
details { display: grid; }
summary { padding: 4px 0; font-weight: 600; cursor: pointer; }
details .check { display: flex; padding: 2px 0; }
</style>
