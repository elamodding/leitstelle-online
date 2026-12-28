<script setup lang="ts">
import { ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import PageTurner from '../../components/PageTurner.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { AdminPopup, FeedbackResults } from '../../types'

/** Auswertung der Frage eines Pop-ups. Ein Klick auf einen Balken zeigt nur diese Antworten. */
const props = defineProps<{ popup: AdminPopup }>()
const emit = defineEmits<{ close: [] }>()
const admin = useAdmin()
const PAGE = 50
const data = ref<FeedbackResults>()
const q = ref('')
const value = ref<number>()
const written = ref(false)
const page = ref(0)
let timer: ReturnType<typeof setTimeout> | undefined

async function load() {
  const at = JSON.stringify([q.value, value.value, written.value, page.value])
  const found = await admin.attempt(() => adminApi.popupAnswers(props.popup.id, { q: q.value.trim() || undefined, value: value.value, written: written.value || undefined, page: page.value }))
  if (found && at === JSON.stringify([q.value, value.value, written.value, page.value])) data.value = found
}
void load()
watch([value, written], () => { page.value = 0; void load() })
watch(q, () => { page.value = 0; clearTimeout(timer); timer = setTimeout(load, 300) })
function turn(to: number) { page.value = to; void load() }

/** Bei Sternen und Gesichtern beginnt die Zählung bei 1. */
const valueOf = (index: number) => (['STARS', 'FACES'].includes(data.value!.question.kind) ? index + 1 : index)
const pick = (index: number) => (value.value = value.value === valueOf(index) ? undefined : valueOf(index))
</script>

<template>
  <BaseDialog title="Antworten" fit @close="emit('close')">
    <div v-if="data" class="answers">
      <h3>{{ data.question.text }}</h3>
      <p class="facts-line"><b>{{ formatNumber(data.total) }}</b> {{ data.total === 1 ? 'Antwort' : 'Antworten' }}<template v-if="data.average != null"> · im Schnitt <b>{{ data.average.toLocaleString('de-DE', { maximumFractionDigits: 1 }) }}</b> von {{ data.question.kind === 'SCALE' ? 10 : 5 }}</template> · <b>{{ formatNumber(data.written) }}</b> mit Text</p>
      <ol v-if="data.counts.length" class="bars">
        <li v-for="(c, i) in data.counts" :key="i">
          <button type="button" :aria-pressed="value === valueOf(i)" :title="`Nur „${c.label}“ zeigen`" @click="pick(i)">
            <span class="name">{{ c.label }}</span><span class="track"><span :style="{ width: `${c.share}%` }" /></span><span class="num">{{ formatNumber(c.count) }}</span><span class="num muted">{{ c.share }} %</span>
          </button>
        </li>
      </ol>
      <p v-if="data.question.kind === 'MULTI'" class="muted">Spieler durften mehreres wählen, die Anteile ergeben zusammen mehr als 100 %.</p>
      <div class="filters">
        <input v-model="q" class="input" type="search" placeholder="Spieler oder Text" aria-label="Antworten durchsuchen" />
        <label v-if="data.question.kind !== 'TEXT'" class="check"><input v-model="written" type="checkbox" /> Nur mit Text</label>
        <button v-if="value !== undefined" type="button" class="btn btn-small" @click="value = undefined">Auswahl aufheben</button>
        <span class="amount">{{ formatNumber(data.found) }} gefunden</span>
      </div>
      <ul v-if="data.answers.length" class="list">
        <li v-for="a in data.answers" :key="a.userId">
          <p><a v-if="admin.can('PLAYERS_VIEW')" :href="`/admin/spieler/${a.userId}`" @click.exact.prevent="admin.go('spieler', a.userId)">{{ a.name }}</a><b v-else>{{ a.name }}</b> <b v-if="a.said">{{ a.said }}</b> <span class="muted time">{{ formatStamp(a.at) }}</span></p>
          <blockquote v-if="a.text">{{ a.text }}</blockquote>
        </li>
      </ul>
      <EmptyNote v-else icon="chat" :title="data.total ? 'Keine Antwort passt dazu' : 'Noch keine Antworten'"><template v-if="!data.total">Sobald Spieler auf das Pop-up antworten, stehen sie hier.</template></EmptyNote>
      <PageTurner :page="page" :size="PAGE" :shown="data.answers.length" :total="data.found" @turn="turn" />
    </div>
    <p v-else class="empty">Wird geladen.</p>
  </BaseDialog>
</template>

<style scoped>
.answers { display: grid; gap: 14px; width: min(860px, 100%); padding: 18px 20px; }
h3 { font-size: 20px; overflow-wrap: anywhere; }
.facts-line b { color: #fff; }
.bars, .list { display: grid; margin: 0; padding: 0; list-style: none; }
.bars { gap: 2px; }
.bars button { display: grid; grid-template-columns: minmax(90px, 32%) minmax(0, 1fr) 44px 48px; align-items: center; gap: 10px; width: 100%; padding: 5px 8px; background: none; border: 0; border-radius: var(--radius); color: var(--text); text-align: left; cursor: pointer; }
.bars button:hover { background: var(--surface-2); }
.bars [aria-pressed='true'] { background: var(--surface-3); box-shadow: inset 3px 0 0 var(--brand-red); }
.track { height: 14px; background: var(--surface-3); border-radius: 0 4px 4px 0; }
.track span { display: block; height: 100%; background: #b3aea4; border-radius: 0 4px 4px 0; }
.num { text-align: right; font-variant-numeric: tabular-nums; }
.name { overflow-wrap: anywhere; line-height: 1.2; }
.list li { padding: 10px 0; border-top: 1px solid var(--line); }
.list p { display: flex; flex-wrap: wrap; gap: 2px 12px; }
.time { margin-left: auto; }
blockquote { margin: 4px 0 0; padding-left: 10px; border-left: 3px solid var(--border); white-space: pre-line; overflow-wrap: anywhere; }
</style>
