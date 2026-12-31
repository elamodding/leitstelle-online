<script setup lang="ts">
import { computed, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { useGame } from '@/game'
import { adminApi } from '../../api'
import FileButton from '../../components/FileButton.vue'
import { compareImport, parseImport, titleOf, type ImportRow } from '../../content'
import { useAdmin } from '../../store'
import type { ContentItem, ContentKind } from '../../types'

const props = defineProps<{ kind: ContentKind; items: ContentItem[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const game = useGame()
const rows = ref<ImportRow[]>()
const pending = computed(() => rows.value?.filter((r) => r.status !== 'same') ?? [])
const LABEL = { new: 'neu', changed: 'geändert', same: 'unverändert' }

async function download() {
  const data = await admin.attempt(() => adminApi.exportContent(props.kind))
  if (!data) return
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }))
  link.download = `${props.kind}.json`
  link.click()
  URL.revokeObjectURL(link.href)
}

async function read(file: File) {
  const parsed = parseImport(await file.text())
  if ('error' in parsed) game.toast(parsed.error, 'error')
  else rows.value = compareImport(props.items, parsed.items)
}

async function importAll() {
  const data = pending.value.map((r) => r.data)
  const done = await admin.run('Import abgeschlossen.', async () => {
    await adminApi.importContent(props.kind, data)
    await admin.loadChoices()
  })
  if (!done) return
  rows.value = undefined
  emit('changed')
}
</script>

<template>
  <div class="actions">
    <button type="button" class="btn" @click="download">Export (JSON)</button>
    <FileButton v-if="admin.can('CONTENT_EDIT')" accept=".json,application/json" label="Import (JSON)" @pick="read" />
    <BaseDialog v-if="rows" title="Import prüfen" @close="rows = undefined">
      <div class="form">
        <p>Neue Einträge werden Entwürfe, vorhandene behalten ihren Zustand. Unveränderte werden übersprungen.</p>
        <table class="table">
          <thead><tr><th>Schlüssel</th><th>Name</th><th>Status</th></tr></thead>
          <tbody>
            <tr v-for="row in rows" :key="row.data.key">
              <td>{{ row.data.key }}</td>
              <td>{{ titleOf(row.data) }}</td>
              <td><span class="tag" :class="{ 'tag-good': row.status === 'new' }">{{ LABEL[row.status] }}</span></td>
            </tr>
          </tbody>
        </table>
        <div class="actions">
          <button type="button" class="btn btn-primary" :disabled="!pending.length" @click="importAll">{{ pending.length }} Einträge importieren</button>
          <button type="button" class="btn" @click="rows = undefined">Abbrechen</button>
        </div>
      </div>
    </BaseDialog>
  </div>
</template>
