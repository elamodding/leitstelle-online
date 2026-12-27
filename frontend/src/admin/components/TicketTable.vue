<script setup lang="ts">
import { formatNumber, formatRelative } from '@/lib/format'
import { CATEGORY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { Ticket } from '@/lib/types'
import { formatStamp } from '../dates'
import { openRow } from '../lists'
import { useAdmin } from '../store'

/** Tickets als Tabelle, ein Klick in die Zeile öffnet sie. */
defineProps<{ tickets: Ticket[] }>()
const admin = useAdmin()
const now = () => Date.now()
</script>

<template>
  <div class="scroll tall">
    <table class="table">
      <thead><tr><th class="num">Nr.</th><th>Betreff</th><th>Art</th><th>Spieler</th><th>Status</th><th>Zuständig</th><th>Zuletzt geändert</th></tr></thead>
      <tbody>
        <tr v-for="ticket in tickets" :key="ticket.id" class="go" @click="openRow($event, () => admin.go('tickets', ticket.id))">
          <td class="num">{{ formatNumber(ticket.id) }}</td>
          <td class="subject"><a :href="`/admin/tickets/${ticket.id}`" @click.exact.prevent="admin.go('tickets', ticket.id)">{{ ticket.subject }}</a></td>
          <td>{{ CATEGORY_LABEL[ticket.category] }}</td>
          <td><button v-if="admin.can('PLAYERS_VIEW')" type="button" class="link" @click="admin.go('spieler', ticket.userId)">{{ ticket.player }}</button><template v-else>{{ ticket.player }}</template></td>
          <td><span class="tag" :class="{ 'tag-bad': ticket.state === 'OPEN', 'tag-good': ticket.state === 'DONE' }">{{ TICKET_STATE_LABEL[ticket.state] }}</span></td>
          <td>{{ ticket.assignee ?? '–' }}</td><td :title="formatStamp(ticket.updatedAt)">{{ formatRelative(ticket.updatedAt, now()) }}</td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.subject { min-width: 180px; overflow-wrap: anywhere; }
</style>
