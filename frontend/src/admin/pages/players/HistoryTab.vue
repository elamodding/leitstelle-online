<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import ChangeList from '../../components/ChangeList.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { AuditEntry } from '../../types'

/** Seitengröße wie in AuditService.search. */
const PAGE = 50
const props = defineProps<{ id: number }>()
const admin = useAdmin()
const entries = ref<AuditEntry[]>()
const more = ref(false)

async function load(append = false) {
  const page = await admin.attempt(() =>
    adminApi.audit({ type: 'player', target: String(props.id), before: append ? entries.value?.at(-1)?.id : undefined }))
  if (!page) return
  entries.value = append ? [...(entries.value ?? []), ...page] : page
  more.value = page.length === PAGE
}
onMounted(load)
</script>

<template>
  <div v-if="entries?.length" class="scroll">
    <table class="table">
      <thead><tr><th>Zeit</th><th>Wer</th><th>Aktion</th><th>Änderung</th></tr></thead>
      <tbody>
        <tr v-for="entry in entries" :key="entry.id">
          <td>{{ formatStamp(entry.createdAt) }}</td>
          <td>{{ entry.adminName }}</td>
          <td>{{ entry.action }}<small v-if="entry.targetName" class="muted target">{{ entry.targetName }}</small></td>
          <td>
            <ChangeList :entry="entry" />
          </td>
        </tr>
      </tbody>
    </table>
  </div>
  <p v-else-if="entries" class="empty">Keine Einträge.</p>
  <p v-if="more" class="empty"><button type="button" class="btn" @click="load(true)">Ältere laden</button></p>
</template>

<style scoped>
.table td { vertical-align: top; }
.target { display: block; }
</style>
