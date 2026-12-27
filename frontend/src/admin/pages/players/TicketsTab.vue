<script setup lang="ts">
import { onMounted, ref } from 'vue'
import type { Ticket } from '@/lib/types'
import { adminApi } from '../../api'
import TicketTable from '../../components/TicketTable.vue'
import { useAdmin } from '../../store'

const props = defineProps<{ id: number }>()
const admin = useAdmin()
const tickets = ref<Ticket[]>()
onMounted(async () => (tickets.value = await admin.attempt(() => adminApi.playerTickets(props.id))))
</script>

<template>
  <TicketTable v-if="tickets?.length" :tickets="tickets" />
  <p v-else-if="tickets" class="empty">Noch keine Tickets.</p>
</template>
