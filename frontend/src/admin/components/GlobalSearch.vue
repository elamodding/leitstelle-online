<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import UiIcon from '@/components/UiIcon.vue'
import { adminApi } from '../api'
import { findPages, type Hit } from '../pages'
import { useAdmin } from '../store'

/** Suche über Seiten, Einstellungen, Spieler, Verbünde und Tickets. Öffnet sich auch mit Strg+K. */
const WAIT_MS = 180
const KIND = { PLAYER: 'Spieler', ALLIANCE: 'Verbund', TICKET: 'Ticket', SETTING: 'Einstellung' }
const admin = useAdmin()
const open = ref(false)
const text = ref('')
const found = ref<(Hit & { kind: string })[]>([])
const active = ref(0)
const input = useTemplateRef<HTMLInputElement>('input')
let timer: ReturnType<typeof setTimeout> | undefined
let latest = 0

const hits = computed(() => !text.value.trim() ? admin.visited.filter((v) => admin.pages.some((p) => p.key === v.page)).map((v) => ({ ...v, kind: 'Zuletzt' })) : [...findPages(text.value, admin.pages, admin.isOwner).map((h) => ({ ...h, kind: h.entry ? 'Reiter' : 'Seite' })), ...found.value])

watch(text, (value) => {
  clearTimeout(timer)
  active.value = 0
  const wanted = ++latest
  if (!value.trim()) {
    found.value = []
    return
  }
  timer = setTimeout(async () => {
    const result = await admin.attempt(() => adminApi.search(value.trim()))
    if (result && wanted === latest) found.value = result.map((h) => ({ ...h, kind: KIND[h.kind] }))
  }, WAIT_MS)
})
async function show() {
  text.value = ''
  found.value = []
  open.value = true
  await nextTick()
  input.value?.focus()
}
function choose(hit: Hit | undefined) {
  if (!hit) return
  open.value = false
  admin.go(hit.page, hit.entry)
}
function move(step: number) {
  if (hits.value.length) active.value = (active.value + step + hits.value.length) % hits.value.length
  void nextTick(() => document.querySelector('.hits [aria-selected=true]')?.scrollIntoView({ block: 'nearest' }))
}
function key(event: KeyboardEvent) {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    void show()
  }
}
onMounted(() => window.addEventListener('keydown', key))
onBeforeUnmount(() => {
  clearTimeout(timer)
  window.removeEventListener('keydown', key)
})
</script>

<template>
  <button type="button" class="opener" @click="show"><UiIcon name="search" /> <span>Suchen</span> <kbd>Strg K</kbd></button>
  <BaseDialog v-if="open" title="Suchen" @close="open = false">
    <div class="form">
      <input
        ref="input" v-model="text" class="input" type="search" placeholder="Seite, Einstellung, Spieler, Verbund oder Ticket" aria-label="Im Admin-Bereich suchen"
        role="combobox" aria-expanded="true" aria-controls="admin-hits" autocomplete="off"
        @keydown.down.prevent="move(1)" @keydown.up.prevent="move(-1)" @keydown.enter.prevent="choose(hits[active])"
      />
      <ul v-if="hits.length" id="admin-hits" class="hits" role="listbox">
        <li v-for="(hit, i) in hits" :key="`${hit.page}/${hit.entry}/${hit.label}`" role="option" :aria-selected="i === active" @pointermove="active = i" @click="choose(hit)">
          <span><strong>{{ hit.label }}</strong><small class="muted">{{ hit.note }}</small></span><span class="tag">{{ hit.kind }}</span>
        </li>
      </ul>
      <p v-else-if="text.trim()" class="empty">Nichts gefunden.</p>
      <p v-if="!text.trim()" class="muted">Zum Beispiel ein Spielername, „Ampel“, „Backup“ oder „Funkrufnamen“.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.opener { display: flex; align-items: center; gap: 8px; margin: 0 10px 6px; padding: 6px 9px; background: var(--surface-2); border: 1px solid var(--border); border-radius: var(--radius); color: var(--text-muted); cursor: pointer; }
.opener:hover { color: #fff; background: var(--hover); }
kbd { margin-left: auto; font: 11px var(--font-body); }
.hits { max-height: 55vh; margin: 0; padding: 0; overflow: auto; list-style: none; }
.hits li { display: flex; align-items: center; gap: 10px; padding: 8px 10px; border-left: 3px solid transparent; cursor: pointer; }
.hits li > span:first-child { display: grid; min-width: 0; margin-right: auto; overflow-wrap: anywhere; }
.hits [aria-selected='true'] { border-color: var(--accent); background: var(--surface-3); }
@media (max-width: 800px) {
  .opener { margin: 0; padding: 8px 10px; }
  .opener span, kbd { display: none; }
}
</style>
