<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { formatStamp } from '../dates'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import ChangeList from '../components/ChangeList.vue'
import PageTitle from '../components/PageTitle.vue'
import { TARGET_LABEL, targetPage } from '../audit'
import { useTyping } from '../lists'
import { useAdmin } from '../store'
import type { AuditEntry } from '../types'

const PAGE = 50
const admin = useAdmin()
const entries = ref<AuditEntry[]>()
const more = ref(false)
const filter = reactive({ q: '', type: '' })
/** Zuletzt abgeschickter Filter, damit „Ältere laden“ nicht halb getippte Suchen mischt. */
let active = { q: '', type: '' }
let latest = 0

async function load(append = false) {
  if (!append) active = { ...filter }
  const wanted = ++latest
  const page = await admin.attempt(() =>
    adminApi.audit({ ...active, before: append ? entries.value?.at(-1)?.id : undefined }))
  if (!page || wanted !== latest) return
  entries.value = append ? [...(entries.value ?? []), ...page] : page
  more.value = page.length === PAGE
}
const now = useTyping(() => filter.q, load)
const reach = (entry: AuditEntry) => {
  const target = targetPage(entry)
  return target && admin.pages.some((p) => p.key === target.page) ? target : undefined
}
/** Leeren darf nur der Owner. 0 = alle Einträge. */
const AGES = [{ days: 0, label: 'Alle Einträge' }, { days: 30, label: 'Älter als 30 Tage' }, { days: 90, label: 'Älter als 90 Tage' }, { days: 365, label: 'Älter als ein Jahr' }]
const days = ref(0)
const clearing = ref(false)
const what = computed(() => (days.value ? `alle Einträge, die älter als ${days.value} Tage sind,` : 'alle Einträge'))
async function clear() {
  clearing.value = true
  const done = await admin.attempt(() => adminApi.clearAudit(days.value))
  clearing.value = false
  if (!done) return
  admin.notify(done.count === 1 ? 'Ein Eintrag gelöscht' : `${formatNumber(done.count)} Einträge gelöscht`)
  Object.assign(filter, { q: '', type: '' })
  await load()
}
onMounted(load)
</script>

<template>
  <section class="page">
    <form class="page-head" @submit.prevent="now">
      <PageTitle />
      <input v-model="filter.q" class="input" type="search" placeholder="Name, Aktion oder Begründung" aria-label="Audit-Log durchsuchen" />
      <select v-model="filter.type" class="input" aria-label="Bereich" @change="load()"><option value="">Alle Bereiche</option><option v-for="(label, key) in TARGET_LABEL" :key="key" :value="key">{{ label }}</option></select>
    </form>
    <div v-if="admin.isOwner && entries?.length" class="clear">
      <label class="field">Audit-Log leeren <select v-model.number="days" class="input"><option v-for="a in AGES" :key="a.days" :value="a.days">{{ a.label }}</option></select></label>
      <ConfirmButton title="Endgültig löschen" word="LEEREN" :disabled="clearing" :text="`Damit löschst du ${what} für das ganze Team, auch in den Akten der Spieler. Das lässt sich nicht rückgängig machen. Danach steht im Audit-Log, dass du es geleert hast.`" @confirm="clear">Leeren …</ConfirmButton>
    </div>
    <div class="scroll">
      <table class="table cards">
        <thead><tr><th>Zeit</th><th>Wer</th><th>Aktion</th><th>Betrifft</th><th>Änderung</th><th>IP</th></tr></thead>
        <tbody>
          <tr v-for="entry in entries" :key="entry.id">
            <td class="time main">{{ formatStamp(entry.createdAt) }}</td>
            <td data-label="Wer">{{ entry.adminName }}</td>
            <td data-label="Aktion">{{ entry.action }}</td>
            <td data-label="Betrifft">
              <button v-if="reach(entry)" type="button" class="link" @click="admin.go(reach(entry)!.page, reach(entry)!.id)">{{ entry.targetName ?? entry.targetId }}</button>
              <template v-else>{{ entry.targetName ?? entry.targetId ?? '–' }}</template>
              <small class="muted kind">{{ entry.targetType && TARGET_LABEL[entry.targetType] }}</small>
            </td>
            <td data-label="Änderung">
              <ChangeList :entry="entry" />
            </td>
            <td class="muted" data-label="IP">{{ entry.ip }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-if="entries && !entries.length" icon="search" title="Keine Einträge gefunden" />
    <p v-if="more" class="empty"><button class="btn" @click="load(true)">Ältere laden</button></p>
  </section>
</template>

<style scoped>
.table td { vertical-align: top; }
.kind { display: block; }
.clear { display: flex; flex-wrap: wrap; align-items: end; gap: 8px; margin-bottom: 12px; }
.time { white-space: nowrap; }
</style>
