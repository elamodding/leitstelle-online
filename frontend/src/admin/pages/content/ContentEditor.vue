<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import MissionForm from '../../components/MissionForm.vue'
import { keyProblem, KINDS, parseEntry, prepare, stable, titleOf, type BuildingData, type EquipmentData, type TrainingData, type VehicleData } from '../../content'
import { useAdmin } from '../../store'
import type { ContentData, ContentItem, ContentKind, MissionContent } from '../../types'
import BuildingTypeForm from './BuildingTypeForm.vue'
import EquipmentForm from './EquipmentForm.vue'
import MissionPreview from './MissionPreview.vue'
import MissionTest from './MissionTest.vue'
import TrainingForm from './TrainingForm.vue'
import VehicleForm from './VehicleForm.vue'
import VersionList from './VersionList.vue'

/** `item` fehlt bei neuen Einträgen, dann gilt `initial`. */
const props = defineProps<{ kind: ContentKind; item?: ContentItem; initial: ContentData; taken: string[] }>()
const emit = defineEmits<{ back: []; saved: [key: string]; copy: [data: ContentData]; removed: [] }>()
const admin = useAdmin()

const data = ref<ContentData>(prepare(props.kind, props.item?.data ?? props.initial))
const active = ref(props.item?.active ?? false)
let baseline = stable(data.value)
/** Text der JSON-Ansicht, `undefined` in der Formularansicht. */
const json = ref<string>()
const error = ref<string>()
/** Erhöht sich, wenn die Daten von außen ersetzt werden. Das Formular baut sich dann neu auf. */
const revision = ref(0)
const versionsRevision = ref(0)
const saving = ref(false)

const single = computed(() => KINDS.find((k) => k.key === props.kind)!.single)
const problem = computed(() => (props.item ? undefined : keyProblem(data.value.key, props.taken)))
const dirty = computed(() =>
  stable(data.value) !== baseline || active.value !== (props.item?.active ?? false) || error.value !== undefined
  // Eine Kopie ist noch nirgends gespeichert.
  || (!props.item && data.value.key !== ''))

const mission = computed<MissionContent>({
  get: () => data.value as unknown as MissionContent,
  set: (value) => (data.value = { ...value, key: data.value.key } as unknown as ContentData),
})

function replace(next: ContentData) {
  data.value = prepare(props.kind, next)
  error.value = undefined
  if (json.value !== undefined) json.value = JSON.stringify(data.value, null, 2)
  revision.value++
}

/** Stände von vor 0.8.0 kennen noch kein Meldebild, dann bleibt das jetzige. */
function loadVersion(old: ContentData) {
  replace(props.kind === 'mission-templates' && !('call' in old) && 'call' in data.value ? { ...old, call: data.value.call } as ContentData : old)
}

watch(() => props.item, (item) => {
  if (!item) return
  active.value = item.active
  replace(item.data)
  baseline = stable(data.value)
  versionsRevision.value++
})

function edit(text: string) {
  json.value = text
  const parsed = parseEntry(props.kind, text)
  if ('error' in parsed) error.value = parsed.error
  else if (props.item && parsed.data.key !== props.item.key) error.value = 'Der Schlüssel lässt sich nicht ändern.'
  else {
    error.value = undefined
    data.value = prepare(props.kind, parsed.data)
  }
}

function showForm() {
  if (error.value === undefined) json.value = undefined
}

async function save() {
  saving.value = true
  const { key } = data.value
  if (await admin.run('Gespeichert.', () => adminApi.saveContent(props.kind, data.value, active.value))) {
    admin.unsaved = false
    emit('saved', key)
  }
  saving.value = false
}

function copy() {
  if (dirty.value && !window.confirm('Ungespeicherte Änderungen nur in die Kopie übernehmen?')) return
  admin.unsaved = false
  emit('copy', data.value)
}

async function remove() {
  if (await admin.run('Entwurf gelöscht.', () => adminApi.deleteContent(props.kind, data.value.key))) {
    admin.unsaved = false
    emit('removed')
  }
}

watch(dirty, (value) => (admin.unsaved = value), { immediate: true })
function discard() {
  admin.unsaved = false
  emit('back')
}
const warn = (event: BeforeUnloadEvent) => dirty.value && event.preventDefault()
window.addEventListener('beforeunload', warn)
onBeforeUnmount(() => {
  admin.unsaved = false
  window.removeEventListener('beforeunload', warn)
})
</script>

<template>
  <div class="page-head">
    <h1>{{ item ? titleOf(data) : `Neu: ${single}` }}</h1>
    <ConfirmButton v-if="dirty" title="Verwerfen" text="Ungespeicherte Änderungen verwerfen?" @confirm="discard">Zurück</ConfirmButton>
    <button v-else type="button" class="btn" @click="emit('back')">Zurück</button>
  </div>
  <div class="actions">
    <label class="check"><input v-model="active" type="checkbox" /> Aktiv</label>
    <button type="button" class="btn btn-primary" :disabled="saving || !!error || !!problem" @click="save">Speichern</button>
    <button v-if="item" type="button" class="btn" :disabled="!!error" @click="copy">Kopie anlegen</button>
    <ConfirmButton v-if="item && !item.active" title="Entwurf löschen" :text="`Entwurf „${titleOf(item.data)}“ löschen?`" @confirm="remove">Entwurf löschen</ConfirmButton>
    <span v-if="dirty" class="muted">Nicht gespeichert</span>
  </div>
  <div class="tabbar" role="group" aria-label="Ansicht">
    <button type="button" :aria-pressed="json === undefined" :disabled="!!error" @click="showForm">Formular</button>
    <button type="button" :aria-pressed="json !== undefined" @click="json ??= JSON.stringify(data, null, 2)">JSON</button>
  </div>
  <div class="box">
    <template v-if="json !== undefined">
      <label class="field">Eintrag als JSON
        <textarea class="input code" rows="24" spellcheck="false" :value="json" :aria-invalid="!!error" @input="edit(($event.target as HTMLTextAreaElement).value)" />
      </label>
      <p v-if="error" class="amount-out" role="alert">{{ error }}</p>
    </template>
    <template v-else>
      <label v-if="!item" class="field">Schlüssel <input v-model.trim="data.key" class="input" autocomplete="off" /></label>
      <p v-else class="muted">Schlüssel: {{ item.key }}</p>
      <MissionForm v-if="kind === 'mission-templates'" :key="revision" v-model="mission" />
      <VehicleForm v-else-if="kind === 'vehicle-types'" :key="`v${revision}`" :model-value="data as VehicleData" :locked="!!item" />
      <EquipmentForm v-else-if="kind === 'equipment-types'" :key="`e${revision}`" :model-value="data as EquipmentData" :locked="!!item" />
      <BuildingTypeForm v-else-if="kind === 'building-types'" :key="`b${revision}`" :model-value="data as BuildingData" :locked="!!item" />
      <TrainingForm v-else :key="`t${revision}`" :model-value="data as TrainingData" :locked="!!item" />
    </template>
    <p v-if="problem" class="muted">Schlüssel: {{ problem }}</p>
  </div>
  <div v-if="kind === 'mission-templates' && !error" class="boxes">
    <MissionPreview :mission="mission" />
    <MissionTest :mission="mission" />
  </div>
  <VersionList v-if="item" :kind="kind" :entry="item.key" :revision="versionsRevision" :dirty="dirty" @load="loadVersion" />
</template>

<style scoped>
.code { font-family: ui-monospace, monospace; }
</style>
