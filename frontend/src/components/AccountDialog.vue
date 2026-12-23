<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { Transaction } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

const PAGE = 50
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const entries = ref<Transaction[]>([])
const more = ref(false)

async function load() {
  const page = await game.attempt(() => api.transactions(entries.value.at(-1)?.id))
  if (!page) return
  entries.value.push(...page)
  more.value = page.length === PAGE
}
onMounted(load)
</script>

<template>
  <BaseDialog title="Kontoauszug" @close="emit('close')">
    <table class="table cards">
      <thead><tr><th>Datum</th><th>Buchung</th><th class="num">Betrag</th><th class="num">Kontostand</th></tr></thead>
      <tbody>
        <tr v-for="entry in entries" :key="entry.id">
          <td>{{ formatDateTime(entry.createdAt) }}</td>
          <td class="main">{{ entry.reason }}</td>
          <td class="num" :class="entry.amount < 0 ? 'out' : 'in'">
            {{ entry.amount > 0 ? '+' : '' }}{{ formatNumber(entry.amount) }}
          </td>
          <td class="num" data-label="Kontostand">{{ formatNumber(entry.balanceAfter) }}</td>
        </tr>
      </tbody>
    </table>
    <p v-if="more" class="empty"><button class="btn" @click="load">Ältere Buchungen laden</button></p>
  </BaseDialog>
</template>

<style scoped>
.in { color: #69db7c; }
.out { color: #ff8787; }
</style>
