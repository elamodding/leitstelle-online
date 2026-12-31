<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { filterItems, KINDS, ORG_LABEL, ORGS, titleOf, type Filter } from '../../content'
import MoreButton from '../../components/MoreButton.vue'
import EmptyNote from '../../components/EmptyNote.vue'
import { useAdmin } from '../../store'
import { openRow, usePart } from '../../lists'
import type { ContentItem, ContentKind } from '../../types'
import { KIND_NAMES } from '@/lib/equipment'
import type { EquipmentType, Org } from '@/lib/types'
import BulkBar from './BulkBar.vue'
import TransferBar from './TransferBar.vue'

const admin = useAdmin()

const props = defineProps<{ kind: ContentKind; items: ContentItem[] }>()
const emit = defineEmits<{ open: [entry: string]; changed: [] }>()
const filter = reactive<Filter>({ q: '', org: '', state: '' })
const selected = ref<string[]>([])
const shown = computed(() => filterItems(props.items, filter))
const { part, rest, step, more } = usePart(() => shown.value, 100, () => JSON.stringify([props.kind, filter]))
const single = computed(() => KINDS.find((k) => k.key === props.kind)!.single)
const allSelected = computed(() => shown.value.length > 0 && shown.value.every((i) => selected.value.includes(i.key)))

// Ausgeblendete Einträge sollen nicht unbemerkt mitgeändert werden.
watch(shown, (list) => (selected.value = selected.value.filter((key) => list.some((i) => i.key === key))))

function toggleAll() {
  selected.value = allSelected.value ? [] : shown.value.map((i) => i.key)
}

function done() {
  selected.value = []
  emit('changed')
}
</script>

<template>
  <div class="filters">
    <input v-model="filter.q" class="input" type="search" placeholder="Name oder Schlüssel" aria-label="Inhalte durchsuchen" />
    <select v-if="kind !== 'equipment-types'" v-model="filter.org" class="input" aria-label="Organisation filtern">
      <option value="">Alle Organisationen</option>
      <option v-for="org in ORGS" :key="org" :value="org">{{ ORG_LABEL[org] }}</option>
    </select>
    <select v-model="filter.state" class="input" aria-label="Zustand filtern">
      <option value="">Aktiv und inaktiv</option>
      <option value="active">Nur aktiv</option>
      <option value="inactive">Nur inaktiv</option>
    </select>
    <span class="amount">{{ shown.length === items.length ? `${items.length} Einträge` : `${shown.length} von ${items.length} Einträgen` }}{{ selected.length ? `, ${selected.length} gewählt` : '' }}</span>
    <TransferBar :kind="kind" :items="items" @changed="done" />
    <button v-if="admin.can('CONTENT_EDIT')" type="button" class="btn btn-primary" @click="emit('open', 'neu')">Neu: {{ single }}</button>
  </div>
  <BulkBar v-if="selected.length && admin.can('CONTENT_EDIT')" :kind="kind" :keys="selected" @changed="done" />
  <div class="scroll tall">
    <table class="table">
      <thead>
        <tr>
          <th><input type="checkbox" :checked="allSelected" aria-label="Alle gefundenen wählen" @change="toggleAll" /></th>
          <th>Name</th><th>Schlüssel</th><th>{{ kind === 'equipment-types' ? 'Art' : 'Organisation' }}</th><th>Zustand</th><th class="num">Verwendet</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="item in part" :key="item.key" class="go" @click="openRow($event, () => emit('open', item.key))">
          <td><input v-model="selected" type="checkbox" :value="item.key" :aria-label="`${titleOf(item.data)} wählen`" /></td>
          <td><button type="button" class="link" @click="emit('open', item.key)">{{ titleOf(item.data) }}</button></td>
          <td class="muted">{{ item.key }}</td>
          <td>{{ kind === 'equipment-types' ? KIND_NAMES[item.data.kind as EquipmentType['kind']] : ORG_LABEL[item.data.org as Org] }}</td>
          <td><span class="tag" :class="{ 'tag-good': item.active }">{{ item.active ? 'Aktiv' : 'Inaktiv' }}</span></td>
          <td class="num">{{ item.used }}</td>
        </tr>
      </tbody>
    </table>
  </div>
  <MoreButton :rest="rest" :step="step" @more="more" />
  <EmptyNote v-if="!shown.length" icon="search" title="Keine Einträge gefunden" />
</template>
