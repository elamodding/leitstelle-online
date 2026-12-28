<script setup lang="ts">
import { ref, watch } from 'vue'
import type { Ticket } from '@/lib/types'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import TicketTable from '../../components/TicketTable.vue'
import { useAdmin } from '../../store'

const props = defineProps<{ id: number; revision: number }>()
const admin = useAdmin()
const tickets = ref<Ticket[]>()
watch(() => props.revision, async () => (tickets.value = await admin.attempt(() => adminApi.playerTickets(props.id)) ?? tickets.value), { immediate: true })
</script>

<template>
  <TicketTable v-if="tickets?.length" :tickets="tickets" />
  <EmptyNote v-else-if="tickets" icon="help" title="Noch keine Tickets" />
</template>
