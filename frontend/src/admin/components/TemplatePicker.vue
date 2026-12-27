<script setup lang="ts">
import { computed, nextTick, ref, useId, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { ORG_KEYS, ORGS } from '@/lib/orgs'
import { searchTemplates, type TemplateChoice } from '@/lib/templateSearch'
import type { Org } from '@/lib/types'

/** Sucht eine Einsatzvorlage: tippen, mit den Pfeiltasten oder der Maus wählen. */
const props = defineProps<{ templates: TemplateChoice[]; label: string }>()
const model = defineModel<string>({ required: true })
const SHOWN = 60
const id = useId()
const text = ref('')
const org = ref<Org | ''>('')
const open = ref(false)
const active = ref(0)
const list = ref<HTMLElement>()
const chosen = computed(() => props.templates.find((t) => t.key === model.value))
const orgs = computed(() => ORG_KEYS.filter((o) => props.templates.some((t) => t.org === o)))
const hits = computed(() => (open.value ? searchTemplates(props.templates, text.value, org.value) : []))
const shown = computed(() => hits.value.slice(0, SHOWN))
watch([text, org], () => (active.value = 0))
watch(orgs, (now) => { if (org.value && !now.includes(org.value)) org.value = '' })

function start() {
  if (open.value) return
  text.value = ''
  active.value = 0
  open.value = true
}
function choose(t: TemplateChoice | undefined) {
  if (!t) return
  model.value = t.key
  open.value = false
}
async function move(by: number) {
  if (!open.value) return start()
  active.value = Math.min(Math.max(0, active.value + by), shown.value.length - 1)
  await nextTick()
  list.value?.children[active.value]?.scrollIntoView({ block: 'nearest' })
}
function leave(event: FocusEvent) {
  if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) open.value = false
}
function enter(event: KeyboardEvent) {
  if (!open.value) return
  event.preventDefault()
  choose(shown.value[active.value])
}
function escape(event: KeyboardEvent) {
  if (!open.value) return
  event.stopPropagation()
  open.value = false
}
</script>

<template>
  <div class="picker" @focusout="leave" @keydown.esc="escape">
    <label :for="id">{{ label }}</label>
    <div class="line">
      <input
        :id="id" class="input" role="combobox" autocomplete="off" aria-autocomplete="list" :aria-expanded="open" :aria-controls="`${id}-list`"
        :aria-activedescendant="open && shown.length ? `${id}-${active}` : undefined"
        :value="open ? text : chosen?.keyword ?? ''" :placeholder="open && chosen ? `${chosen.keyword} – tippen zum Suchen` : 'Stichwort suchen, zum Beispiel „Keller“'"
        @focus="start" @click="start" @input="start(); text = ($event.target as HTMLInputElement).value"
        @keydown.down.prevent="move(1)" @keydown.up.prevent="move(-1)" @keydown.enter="enter"
      />
      <select v-if="orgs.length > 1" v-model="org" class="input org" aria-label="Nur diese Organisation" @change="open = true">
        <option value="">Alle Organisationen</option>
        <option v-for="o in orgs" :key="o" :value="o">{{ ORGS[o].name }}</option>
      </select>
    </div>
    <div v-if="open" class="drop">
      <p class="muted" role="status">{{ hits.length ? `${formatNumber(hits.length)} ${hits.length === 1 ? 'Vorlage' : 'Vorlagen'}${hits.length > SHOWN ? `, die ersten ${SHOWN} sind zu sehen` : ''}` : 'Dazu gibt es keine Vorlage.' }}</p>
      <ul :id="`${id}-list`" ref="list" role="listbox" :aria-label="label">
        <li
          v-for="(t, i) in shown" :id="`${id}-${i}`" :key="t.key" role="option" :aria-selected="t.key === model" :class="{ active: i === active }"
          @mousedown.prevent @click="choose(t)" @mousemove="active = i"
        >
          <span class="dot" :style="{ background: t.org ? ORGS[t.org].color : undefined }" />
          <span class="name">{{ t.keyword }}</span>
          <small class="muted">{{ [t.org && ORGS[t.org].name, t.credits !== undefined && `${formatNumber(t.credits)} Credits`].filter(Boolean).join(' · ') }}</small>
        </li>
      </ul>
    </div>
  </div>
</template>

<style scoped>
.picker { position: relative; display: grid; gap: 4px; min-width: 0; }
.line { display: flex; flex-wrap: wrap; gap: 6px; }
.line .input { flex: 2 1 190px; min-width: 0; }
.line .org { flex: 1 1 140px; }
.drop { position: absolute; z-index: 1100; top: 100%; left: 0; right: 0; margin-top: 4px; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); box-shadow: 0 12px 30px #000a; }
.drop p { margin: 0; padding: 7px 10px; border-bottom: 1px solid var(--line); font-size: 13px; }
ul { max-height: 300px; margin: 0; padding: 4px; overflow: auto; list-style: none; }
li { display: grid; grid-template-columns: 10px 1fr; align-items: center; gap: 0 9px; padding: 6px 8px; border-radius: var(--radius); cursor: pointer; }
li.active { background: var(--hover); }
li[aria-selected='true'] .name { font-weight: 600; }
li small { grid-column: 2; }
.dot { width: 10px; height: 10px; border-radius: 50%; background: var(--text-muted); }
.name { overflow-wrap: anywhere; }
</style>
