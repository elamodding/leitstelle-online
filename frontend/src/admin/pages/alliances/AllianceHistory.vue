<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { formatDateTime } from '@/lib/format'
import { adminApi } from '../../api'
import ChangeList from '../../components/ChangeList.vue'
import { useAdmin } from '../../store'
import type { AuditEntry } from '../../types'

/** Zeilen je Antwort, wie in AuditService.search. */
const PAGE_SIZE = 50
const props = defineProps<{ id: number; revision: number }>()
const admin = useAdmin()
const entries = ref<AuditEntry[]>()
const more = ref(false)

async function load(append = false) {
  const found = await admin.attempt(() => adminApi.audit({
    type: 'alliance', target: String(props.id), before: append ? entries.value?.at(-1)?.id : undefined,
  }))
  if (!found) return
  entries.value = append ? [...(entries.value ?? []), ...found] : found
  more.value = found.length === PAGE_SIZE
}
onMounted(load)
watch(() => props.revision, () => load())
</script>

<template>
  <div class="box">
    <h2>Verlauf</h2>
    <div class="scroll">
      <table class="table">
        <thead><tr><th>Zeit</th><th>Wer</th><th>Aktion</th><th>Änderung</th></tr></thead>
        <tbody>
          <tr v-for="entry in entries" :key="entry.id">
            <td>{{ formatDateTime(entry.createdAt) }}</td>
            <td>{{ entry.adminName }}</td>
            <td>{{ entry.action }}</td>
            <td class="changes">
              <p v-if="entry.targetName">{{ entry.targetName }}</p>
              <ChangeList :entry="entry" />
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="entries && !entries.length" class="empty">Noch keine Einträge.</p>
    <div v-if="more" class="actions"><button type="button" class="btn" @click="load(true)">Ältere laden</button></div>
  </div>
</template>

<style scoped>
.table td { vertical-align: top; }
</style>
