<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import { adminApi } from '../api'
import { clone, emptyData, freeKey, KINDS, parseRoute } from '../content'
import { useAdmin } from '../store'
import type { ContentData, ContentItem, ContentKind } from '../types'
import ContentEditor from './content/ContentEditor.vue'
import ContentList from './content/ContentList.vue'
import PageTitle from '../components/PageTitle.vue'

const admin = useAdmin()
const route = computed(() => parseRoute(admin.id))
const loaded = shallowRef<{ kind: ContentKind; items: ContentItem[] }>()
/** Vorlage für „Kopie anlegen“, bis die neue Seite sie übernommen hat. */
const copied = ref<{ kind: ContentKind; data: ContentData }>()

const items = computed(() => (loaded.value?.kind === route.value.kind ? loaded.value.items : undefined))
const item = computed(() => items.value?.find((i) => i.key === route.value.entry))
const isNew = computed(() => route.value.entry === 'neu')
const initial = computed(() =>
  copied.value?.kind === route.value.kind ? copied.value.data : emptyData(route.value.kind))

async function load() {
  const kind = route.value.kind
  const found = await admin.attempt(() => adminApi.content(kind))
  if (found && kind === route.value.kind) loaded.value = { kind, items: found }
}
watch(() => route.value.kind, load, { immediate: true })
watch(() => admin.id, () => !isNew.value && (copied.value = undefined))

const open = (entry?: string) => admin.go('inhalte', entry ? `${route.value.kind}/${entry}` : route.value.kind)

async function saved(key: string) {
  await admin.attempt(admin.loadChoices)
  await load()
  if (isNew.value) open(key)
}

function copy(data: ContentData) {
  const key = freeKey(data.key, items.value?.map((i) => i.key) ?? [])
  copied.value = { kind: route.value.kind, data: { ...clone(data), key } }
  open('neu')
}

async function removed() {
  open()
  await admin.attempt(admin.loadChoices)
  await load()
}
</script>

<template>
  <section class="page">
    <template v-if="!route.entry">
      <div class="page-head"><PageTitle /></div>
      <nav class="tabbar" aria-label="Art der Inhalte">
        <button
          v-for="kind in KINDS" :key="kind.key" type="button" :aria-pressed="route.kind === kind.key"
          @click="admin.go('inhalte', kind.key)"
        >{{ kind.label }}</button>
      </nav>
      <ContentList v-if="items" :key="route.kind" :kind="route.kind" :items="items" @open="open" @changed="load" />
      <p v-else class="empty">Wird geladen.</p>
    </template>
    <ContentEditor
      v-else-if="items && (isNew || item)" :key="`${route.kind}/${route.entry}`" :kind="route.kind" :item="item"
      :initial="initial" :taken="items.map((i) => i.key)" @saved="saved" @copy="copy" @removed="removed"
    />
    <template v-else>
      <p class="empty">{{ items ? 'Diesen Eintrag gibt es nicht.' : 'Wird geladen.' }}</p>
      <div class="actions"><button type="button" class="btn" @click="open()">Zurück</button></div>
    </template>
  </section>
</template>
