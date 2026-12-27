<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { MAX_RANKS, moveRank, RIGHTS } from '@/lib/alliance'
import type { Rank, RankDraft, Right } from '@/lib/types'

/** Alle Ränge eines Verbunds: Namen, Farben, Reihenfolge und Rechte. Gespeichert wird alles auf einmal. */
const props = defineProps<{ ranks: Rank[]; members: { rank: Rank }[]; busy?: boolean }>()
const emit = defineEmits<{ save: [ranks: RankDraft[], known: number[]]; close: []; changed: [value: boolean] }>()
const COLORS = ['#e8590c', '#fab005', '#40c057', '#15aabf', '#cc5de8', '#f783ac', '#94d82d', '#868e96']

const copy = (): RankDraft[] => props.ranks.map(({ id, name, color, rights }) => ({ id, name, color, rights: [...rights] }))
const draft = ref(copy())
/** Ränge, von denen der Entwurf ausging. */
const known = ref(props.ranks.map((r) => r.id))
const stored = ref(JSON.stringify(copy()))
const changed = computed(() => JSON.stringify(draft.value) !== stored.value)
// Neue Werte vom Server ersetzen nur einen unveränderten Entwurf.
watch(() => JSON.stringify(copy()), (next) => {
  if (!changed.value || next === JSON.stringify(draft.value)) {
    draft.value = copy()
    known.value = props.ranks.map((r) => r.id)
  }
  stored.value = next
})
watch(changed, (value) => emit('changed', value))

const holders = (id?: number) => props.members.filter((m) => m.rank.id === id).length
const last = computed(() => draft.value.length - 1)

function toggle(rank: RankDraft, right: Right) {
  rank.rights = RIGHTS.map((r) => r.key).filter((r) => (r === right) !== rank.rights.includes(r))
}
function add() {
  const color = COLORS.find((c) => !draft.value.some((r) => r.color === c)) ?? COLORS[0]!
  draft.value.splice(last.value, 0, { name: '', color, rights: [] })
}
function drop(index: number) {
  const rank = draft.value[index]!
  const count = holders(rank.id)
  if (count && !confirm(`Den Rang „${rank.name}“ ${count === 1 ? 'hat ein Mitglied' : `haben ${count} Mitglieder`}. Danach gilt für ${count === 1 ? 'es' : 'sie'} „${draft.value[last.value]!.name}“.`)) return
  draft.value.splice(index, 1)
}
</script>

<template>
  <form class="editor" @submit.prevent="emit('save', draft, known)">
    <p class="muted">Oben steht der höchste Rang. Wer Ränge vergibt oder Mitglieder entfernt, kann das nur bei allen, die unter ihm stehen.</p>
    <ol>
      <li v-for="(rank, i) in draft" :key="rank.id ?? `neu${i}`" :style="{ borderColor: rank.color }">
        <div class="head">
          <input v-model="rank.color" type="color" :aria-label="`Farbe von ${rank.name || 'neuem Rang'}`" />
          <input v-model="rank.name" class="input" required minlength="2" maxlength="30" placeholder="Name des Rangs" aria-label="Name des Rangs" />
          <span class="muted">{{ i === 0 ? 'Leitung' : i === last ? 'neue Mitglieder' : '' }}</span>
          <template v-if="i > 0 && i < last">
            <button type="button" class="btn btn-small" :disabled="i === 1" :aria-label="`${rank.name} nach oben`" @click="draft = moveRank(draft, i, -1)">↑</button>
            <button type="button" class="btn btn-small" :disabled="i === last - 1" :aria-label="`${rank.name} nach unten`" @click="draft = moveRank(draft, i, 1)">↓</button>
            <button type="button" class="btn btn-small" :aria-label="`${rank.name} löschen`" @click="drop(i)">Löschen</button>
          </template>
        </div>
        <p v-if="i === 0" class="muted">Darf alles und gehört immer genau einem Mitglied.</p>
        <div v-else class="rights" role="group" :aria-label="`Rechte von ${rank.name}`">
          <label v-for="right in RIGHTS" :key="right.key" :title="right.hint"><input type="checkbox" :checked="rank.rights.includes(right.key)" @change="toggle(rank, right.key)" /> {{ right.label }}</label>
        </div>
      </li>
    </ol>
    <details>
      <summary>Was die Rechte bedeuten</summary>
      <dl><template v-for="right in RIGHTS" :key="right.key"><dt>{{ right.label }}</dt><dd>{{ right.hint }}</dd></template></dl>
    </details>
    <div class="foot">
      <button class="btn btn-primary" :disabled="busy || !changed">Ränge speichern</button>
      <button type="button" class="btn" :disabled="draft.length >= MAX_RANKS" @click="add">Rang hinzufügen</button>
      <button type="button" class="btn" @click="draft = copy(); known = ranks.map((r) => r.id); emit('close')">{{ changed ? 'Verwerfen' : 'Schließen' }}</button>
    </div>
  </form>
</template>

<style scoped>
.editor { display: grid; gap: 10px; min-width: 0; }
ol { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; }
li { display: grid; gap: 8px; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-left-width: 4px; border-radius: var(--radius); }
.head, .foot { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.head .input { flex: 1 1 160px; min-width: 0; }
.head [type='color'] { width: 40px; height: 32px; padding: 2px; background: var(--surface-3); border: 1px solid var(--line); border-radius: var(--radius); }
.rights { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 4px 12px; }
.rights label { display: flex; align-items: center; gap: 6px; }
dl { display: grid; grid-template-columns: max-content minmax(0, 1fr); gap: 4px 14px; margin: 8px 0 0; }
dt { font-weight: 600; }
dd { margin: 0; color: var(--text-muted); }
summary { cursor: pointer; }
</style>
