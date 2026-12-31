<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { eventEffects } from '@/lib/events'
import { formatNumber } from '@/lib/format'
import type { GameEvent } from '@/lib/types'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'
import type { EventRow, EventTemplate } from '../types'
import EventForm from './events/EventForm.vue'

const admin = useAdmin()
const events = ref<EventRow[]>()
const templates = ref<EventTemplate[]>([])

async function load() {
  const result = await admin.attempt(adminApi.events)
  if (!result) return
  events.value = result.events
  templates.value = result.templates
}
onMounted(load)

/** `neu` öffnet ein leeres Formular, sonst die Nummer des Events. */
const edited = computed(() => events.value?.find((e) => String(e.event.id) === admin.id)?.event)
function state(event: GameEvent) {
  const now = Date.now()
  if (new Date(event.startAt).getTime() > now) return { text: 'geplant', style: '' }
  return new Date(event.endAt).getTime() > now ? { text: 'läuft', style: 'tag-good' } : { text: 'beendet', style: '' }
}
async function saved() {
  await load()
  admin.go('events')
}
async function remove(id: number) {
  if (await admin.run('Event gelöscht', () => adminApi.deleteEvent(id))) await load()
}
</script>

<template>
  <EventForm v-if="events && admin.id && (admin.id === 'neu' || edited)" :key="admin.id" :event="edited" :templates="templates" @saved="saved" />
  <section v-else class="page">
    <div class="page-head">
      <PageTitle />
      <button v-if="admin.can('EVENTS_EDIT')" class="btn btn-primary" @click="admin.go('events', 'neu')">Neues Event</button>
    </div>
    <HelpNote>Ein Event beginnt und endet von selbst. Laufen mehrere gleichzeitig, zählen die Zuschläge zusammen, beim Rabatt gilt der höchste.</HelpNote>
    <article v-for="{ event, players, claimed } in events" :key="event.id" class="box">
      <div class="page-head">
        <h2>{{ event.name }}</h2>
        <span class="tag" :class="state(event).style">{{ state(event).text }}</span>
        <button class="btn btn-small" :aria-label="`${event.name} ${admin.can('EVENTS_EDIT') ? 'bearbeiten' : 'ansehen'}`" @click="admin.go('events', event.id)">{{ admin.can('EVENTS_EDIT') ? 'Bearbeiten' : 'Ansehen' }}</button>
        <ConfirmButton v-if="admin.can('EVENTS_EDIT')" small title="Löschen" :text="`„${event.name}“ löschen? Ein laufendes Event endet sofort, nicht abgeholte Belohnungen verfallen.`" @confirm="remove(event.id)">Löschen</ConfirmButton>
      </div>
      <p class="muted">{{ formatStamp(event.startAt) }} bis {{ formatStamp(event.endAt) }}</p>
      <p>{{ eventEffects(event).join(' · ') || 'Nur Gestaltung' }}</p>
      <p v-if="event.goal" class="muted">{{ formatNumber(players) }} Spieler machen mit, {{ formatNumber(claimed) }} haben die Belohnung abgeholt.</p>
    </article>
    <EmptyNote v-if="events && !events.length" icon="calendar" title="Noch kein Event geplant">Mit „Neues Event“ legst du Zeitraum, Zuschläge und Belohnung fest.</EmptyNote>
  </section>
</template>

<style scoped>
.page-head h2 { margin-right: auto; }
</style>
