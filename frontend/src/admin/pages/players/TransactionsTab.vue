<script setup lang="ts">
import { ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import type { Transaction } from '@/lib/types'
import { adminApi } from '../../api'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'

const PAGE = 50
const props = defineProps<{ id: number; initial: Transaction[] }>()
const admin = useAdmin()
const entries = ref<Transaction[]>([])
const more = ref(false)
const busy = ref(false)
watch(() => props.initial, (value) => {
  entries.value = value
  more.value = value.length === PAGE
}, { immediate: true })

async function older() {
  const last = entries.value.at(-1)
  if (!last) return
  busy.value = true
  const page = await admin.attempt(() => adminApi.playerTransactions(props.id, last.id))
  busy.value = false
  if (!page) return
  entries.value = [...entries.value, ...page]
  more.value = page.length === PAGE
}
</script>

<template>
  <div v-if="entries.length" class="scroll">
    <table class="table">
      <thead><tr><th>Zeit</th><th>Grund</th><th class="num">Betrag</th><th class="num">Kontostand</th></tr></thead>
      <tbody>
        <tr v-for="entry in entries" :key="entry.id">
          <td>{{ formatStamp(entry.createdAt) }}</td>
          <td>{{ entry.reason }}</td>
          <td class="num" :class="entry.amount < 0 ? 'amount-out' : 'amount-in'">{{ entry.amount > 0 ? '+' : '' }}{{ formatNumber(entry.amount) }}</td>
          <td class="num">{{ formatNumber(entry.balanceAfter) }}</td>
        </tr>
      </tbody>
    </table>
  </div>
  <p v-else class="empty">Keine Kontobewegungen.</p>
  <p v-if="more" class="empty"><button type="button" class="btn" :disabled="busy" @click="older">Ältere laden</button></p>
</template>
