<script setup lang="ts">
import { computed } from 'vue'
import { formatRelative } from '@/lib/format'
import { CATEGORY_LABEL, PRIORITY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { Ticket } from '@/lib/types'
import { formatStamp } from '../dates'
import { openRow } from '../lists'
import { useAdmin } from '../store'

/** Tickets als Tabelle, ein Klick in die Zeile öffnet sie. Mit `selected` lassen sich mehrere ankreuzen. */
const props = defineProps<{ tickets: Ticket[] }>()
const selected = defineModel<number[]>('selected')
const admin = useAdmin()
const now = () => Date.now()
const all = computed(() => props.tickets.length > 0 && props.tickets.every((t) => selected.value?.includes(t.id)))
const toggle = (id: number) => { selected.value = selected.value?.includes(id) ? selected.value.filter((i) => i !== id) : [...selected.value ?? [], id] }
</script>

<template>
  <div class="scroll tall">
    <table class="table">
      <thead><tr>
        <th v-if="selected"><input type="checkbox" :checked="all" aria-label="Alle auf dieser Seite auswählen" @change="selected = all ? [] : tickets.map((t) => t.id)" /></th>
        <th class="num">Nr.</th><th>Betreff</th><th>Dringlichkeit</th><th>Art</th><th>Spieler</th><th>Status</th><th>Zuständig</th><th>Zuletzt geändert</th></tr></thead>
      <tbody>
        <tr v-for="ticket in tickets" :key="ticket.id" class="go" @click="openRow($event, () => admin.go('tickets', ticket.id))">
          <td v-if="selected" @click.stop><input type="checkbox" :checked="selected.includes(ticket.id)" :aria-label="`Ticket ${ticket.id} auswählen`" @change="toggle(ticket.id)" /></td>
          <td class="num">{{ ticket.id }}</td>
          <td class="subject"><a :href="`/admin/tickets/${ticket.id}`" @click.exact.prevent="admin.go('tickets', ticket.id)">{{ ticket.subject }}</a>
            <span v-if="ticket.labels?.length || ticket.parentId" class="chips"><span v-if="ticket.parentId" class="tag">gehört zu Nr. {{ ticket.parentId }}</span><span v-for="label in ticket.labels" :key="label" class="tag">{{ label }}</span></span></td>
          <td><span class="priority" :class="ticket.priority?.toLowerCase()">{{ ticket.priority && PRIORITY_LABEL[ticket.priority] }}</span></td>
          <td>{{ CATEGORY_LABEL[ticket.category] }}</td>
          <td><button v-if="admin.can('PLAYERS_VIEW')" type="button" class="link" @click="admin.go('spieler', ticket.userId)">{{ ticket.player }}</button><template v-else>{{ ticket.player }}</template></td>
          <td><span class="tag" :class="{ 'tag-bad': ticket.state === 'OPEN', 'tag-good': ticket.state === 'DONE' }">{{ TICKET_STATE_LABEL[ticket.state] }}</span>
            <span v-if="ticket.needsAnswer" class="turn">Team ist dran</span><span v-if="ticket.rating" class="muted"> {{ ticket.rating }} von 5 ★</span></td>
          <td>{{ ticket.assignee ?? '–' }}</td><td :title="formatStamp(ticket.updatedAt)">{{ formatRelative(ticket.updatedAt, now()) }}</td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.subject { min-width: 180px; overflow-wrap: anywhere; }
.subject .chips { margin-top: 4px; }
.priority::before { content: ''; display: inline-block; width: 9px; height: 9px; margin-right: 6px; border-radius: 50%; background: var(--text-muted); }
.priority.urgent { font-weight: 700; }
.priority.urgent::before { background: var(--brand-red); }
.priority.high::before { background: #ff922b; }
.priority.normal::before { background: #51a35f; }
.turn { display: block; font-size: 12px; color: #ffa94d; }
</style>
