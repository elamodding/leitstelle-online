<script setup lang="ts">
import { computed } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { SystemOverview } from '../../types'

/** Backups und Straßendaten. Die Arbeit erledigt ein eigener Dienst auf dem Server. */
const props = defineProps<{ tasks: SystemOverview['tasks']; routing: SystemOverview['routing'] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const TASKS: Record<string, string> = { backup: 'Backup', restore: 'Wiederherstellung', reset: 'Hard-Reset', routing: 'Neuimport der Straßendaten' }
const status = computed(() => props.tasks.status)
const report = computed(() => {
  const s = status.value
  if (props.tasks.waiting) return 'Ein Auftrag wartet auf seinen Start.'
  if (!s?.state || !s.task) return ''
  const name = TASKS[s.task] ?? s.task
  if (s.state === 'RUNNING' && !props.tasks.busy) return `${name}: abgebrochen, der Server hat kein Ende gemeldet.`
  if (s.state === 'RUNNING') return `${name} läuft${s.startedAt ? ` seit ${formatStamp(s.startedAt)}` : ''} …`
  return `${name} ${s.state === 'DONE' ? 'abgeschlossen' : 'fehlgeschlagen'}${s.finishedAt ? ` am ${formatStamp(s.finishedAt)}` : ''}${s.message ? `: ${s.message}` : ''}`
})
const megabytes = (bytes: number) => `${(bytes / 2 ** 20).toLocaleString('de-DE', { maximumFractionDigits: 1 })} MB`

async function start(action: () => Promise<unknown>) {
  if (await admin.run('Auftrag erteilt', action)) emit('changed')
}
</script>

<template>
  <section class="box">
    <h2>Backups und Straßendaten</h2>
    <p v-if="!tasks.available" class="muted">Auf diesem Server fehlt der Dienst für Aufträge. Führe den Installer mit --repair aus oder nutze den Befehl leitstelle-live auf dem Server.</p>
    <template v-else>
      <p v-if="report" role="status" :class="{ failed: !tasks.waiting && status?.state === 'FAILED' }">{{ report }}</p>
      <div class="actions">
        <button class="btn" :disabled="tasks.busy" @click="start(adminApi.backup)">Backup jetzt erstellen</button>
        <ConfirmButton
          v-if="admin.isOwner" title="Neu importieren" word="STRASSENDATEN" :disabled="tasks.busy"
          text="Das Spiel lädt die Straßendaten neu und berechnet das Straßennetz. Für ganz Deutschland dauert das bis zu zwei Stunden, solange ist das Spiel nicht erreichbar."
          @confirm="start(adminApi.rebuildRouting)"
        >
          Straßendaten neu importieren
        </ConfirmButton>
        <span class="muted">Routing: {{ routing.available ? `bereit, Stand der Straßendaten ${routing.dataDate ? formatStamp(routing.dataDate) : 'unbekannt'}` : 'antwortet nicht' }}</span>
      </div>
      <div v-if="status?.backups?.length" class="scroll">
        <table class="table">
          <thead><tr><th>Backup</th><th>Erstellt</th><th class="num">Größe</th><th /></tr></thead>
          <tbody>
            <tr v-for="backup in status.backups" :key="backup.name">
              <td>{{ backup.name }}</td><td>{{ formatStamp(backup.createdAt) }}</td><td class="num">{{ megabytes(backup.size) }}</td>
              <td class="num">
                <ConfirmButton
                  v-if="admin.isOwner" small title="Wiederherstellen" :word="backup.name" :disabled="tasks.busy"
                  :text="`Der ganze Spielstand springt auf ${formatStamp(backup.createdAt)} zurück. Alles, was seitdem geschah, geht verloren, auch das Audit-Log. Vorher entsteht ein Sicherheitsbackup. Danach melden sich alle neu an.`"
                  @confirm="start(() => adminApi.restore(backup.name))"
                >
                  Wiederherstellen
                </ConfirmButton>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="muted">Noch keine Backups.</p>
    </template>
  </section>
</template>

<style scoped>
.failed { color: #ff8787; }
</style>
