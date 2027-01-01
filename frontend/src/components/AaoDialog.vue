<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { describePreset, foldersOf, startersFor, textOn } from '@/lib/aao'
import { api, viewedPlayer } from '@/lib/api'
import { ORG_NAMES } from '@/lib/orgs'
import type { AaoItem, AaoKind, AaoPreset, AaoShare, Org } from '@/lib/types'
import AaoShared from './AaoShared.vue'
import BaseDialog from './BaseDialog.vue'
import UiIcon from './UiIcon.vue'

/** Editor für die Alarm- und Ausrückeordnung. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const deleting = ref<number>()
const tab = ref<'own' | 'shared'>('own')
const SHARES: Record<AaoShare, string> = { none: 'Nur ich', alliance: 'Mein Verbund', friends: 'Verbund und Freunde' }
/** Ohne Freundesliste bleibt nur der Verbund. */
const sharesFor = (current: AaoShare = 'none') => (Object.keys(SHARES) as AaoShare[]).filter((s) => s !== 'friends' || current === s || game.has('friends'))

interface Row {
  /** `role:LF` oder `type:lf-20`. Das erste ist gemeint, die übrigen gelten ebenso. */
  choices: string[]
  count: number
  buildingId?: number
}
interface Draft extends Pick<AaoPreset, 'name' | 'hotkey' | 'color' | 'folder' | 'orgs' | 'fillUp' | 'direct' | 'share' | 'source'> {
  id?: number
  rows: Row[]
  words: string
}
const draft = ref<Draft>()

const taken = computed(() => new Map(game.aao.filter((p) => p.hotkey && p.id !== draft.value?.id).map((p) => [p.hotkey, p.name])))
const stationName = (id: number) => game.buildings.get(id)?.name
const describe = (items: AaoItem[]) => describePreset(items, game.vehicleRoles, game.vehicleTypes, stationName)
const folders = computed(() => foldersOf(game.aao))
/** Eigene Wachen mit Fahrzeugen, dazu die schon gewählten. */
const stations = computed(() => {
  const used = new Set([...game.vehicles.values()].map((v) => v.buildingId))
  return [...game.buildings.values()].filter((b) => b.userId === game.me?.id && !b.allianceId && used.has(b.id))
    .sort((a, b) => a.name.localeCompare(b.name, 'de', { numeric: true }))
})
const orgs = computed(() => [...new Set(game.buildingTypes.map((t) => t.org))])
const wordsOf = (text: string) => [...new Set(text.split(',').map((w) => w.trim()).filter(Boolean))]
const problem = computed(() => {
  const d = draft.value
  if (!d) return ''
  if (!d.name.trim()) return 'Gib der Vorlage einen Namen.'
  if (d.rows.some((r) => r.choices.some((c) => !c))) return 'Wähle in jeder Zeile eine Fahrzeugart.'
  if (d.rows.some((r) => !Number.isInteger(r.count) || r.count < 1 || r.count > 50)) return 'Die Anzahl liegt zwischen 1 und 50.'
  if (d.rows.some((r) => new Set(r.choices).size < r.choices.length)
    || new Set(d.rows.map((r) => `${[...r.choices].sort().join()}@${r.buildingId ?? ''}`)).size < d.rows.length) return 'Eine Fahrzeugart kommt doppelt vor.'
  const words = wordsOf(d.words)
  if (words.length > 10 || words.some((w) => w.length > 40)) return 'Möglich sind bis zu 10 Stichworte mit höchstens 40 Zeichen.'
  return ''
})
const suggestions = computed(() => startersFor([...game.vehicles.values()], game.typeOf, game.aao))

const freeKey = () => [1, 2, 3, 4, 5, 6, 7, 8, 9].find((key) => !game.aao.some((p) => p.hotkey === key))
const code = (k: AaoKind) => `${k.kind}:${k.key}`
function kindOf(choice: string): AaoKind {
  const [kind, key] = choice.split(':') as [AaoKind['kind'], string]
  return { kind, key }
}
function create() {
  draft.value = { name: '', hotkey: freeKey(), color: '#c92a2a', folder: '', orgs: [], words: '', fillUp: true, direct: false, share: 'none', rows: [{ choices: ['role:LF'], count: 1 }] }
}
function edit(preset: AaoPreset, copy = false) {
  draft.value = {
    ...preset,
    id: copy ? undefined : preset.id,
    name: copy ? `${preset.name.slice(0, 22)} (Kopie)` : preset.name,
    hotkey: copy ? freeKey() : preset.hotkey,
    share: copy ? 'none' : preset.share,
    source: copy ? undefined : preset.source,
    orgs: [...preset.orgs],
    words: preset.words.join(', '),
    rows: preset.items.map((i) => ({ choices: [code(i), ...(i.or ?? []).map(code)], count: i.count, buildingId: i.buildingId })),
  }
}
function toggleOrg(org: Org) {
  const d = draft.value
  if (d) d.orgs = d.orgs.includes(org) ? d.orgs.filter((o) => o !== org) : [...d.orgs, org]
}

async function run(action: () => Promise<AaoPreset[]>) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) game.apply({ type: 'aao.updated', at: '', data: result })
  busy.value = false
  return !!result
}

async function save() {
  const d = draft.value
  if (!d || problem.value) return
  const items = d.rows.map(({ choices, count, buildingId }): AaoItem => {
    const [first, ...or] = choices.map(kindOf)
    return { ...first!, count, buildingId, ...(or.length ? { or } : {}) }
  })
  if (await run(() => api.saveAao(d.id, {
    name: d.name.trim(), hotkey: d.hotkey, color: d.color, folder: d.folder.trim(), words: wordsOf(d.words), orgs: d.orgs, fillUp: d.fillUp, direct: d.direct, share: d.share, follow: !!d.source, items,
  }))) draft.value = undefined
}

/** Freigabe direkt in der Liste ändern. */
async function share(preset: AaoPreset, value: AaoShare) {
  if (await run(() => api.shareAao(preset.id, value))) {
    // Sonst macht das offene Formular die Änderung beim Speichern rückgängig.
    if (draft.value?.id === preset.id) draft.value.share = value
    game.toast(value === 'none' ? `„${preset.name}“ siehst nur noch du.` : `„${preset.name}“ ist freigegeben: ${SHARES[value]}.`, 'success')
  }
}

/** Übernimmt Vorschläge, freie Tasten vergibt es gleich mit. */
async function adopt(list: typeof suggestions.value) {
  for (const suggestion of [...list]) {
    if (!(await run(() => api.saveAao(undefined, { ...suggestion, hotkey: freeKey() })))) return
  }
}

async function remove(id: number) {
  if (deleting.value !== id) {
    deleting.value = id
    return
  }
  deleting.value = undefined
  if (await run(() => api.deleteAao(id)) && draft.value?.id === id) draft.value = undefined
}

function move(index: number, by: number) {
  const ids = game.aao.map((p) => p.id)
  const [id] = ids.splice(index, 1)
  if (id !== undefined) ids.splice(index + by, 0, id)
  void run(() => api.orderAao(ids))
}
</script>

<template>
  <BaseDialog title="Alarm- und Ausrückeordnung" @close="emit('close')">
    <nav v-if="!viewedPlayer" class="tabs" role="tablist" aria-label="Alarmvorlagen">
      <button type="button" role="tab" :aria-selected="tab === 'own'" @click="tab = 'own'">Meine Vorlagen</button>
      <button type="button" role="tab" :aria-selected="tab === 'shared'" @click="tab = 'shared'">Von Verbund und Freunden</button>
    </nav>
    <AaoShared v-if="tab === 'shared'" />
    <template v-else>
    <p class="text muted">
      Eine Vorlage wählt im Einsatzfenster die nächsten freien Fahrzeuge nach Fahrzeit aus. Mit den Tasten 1 bis 9 geht das ohne Maus. Hat sie Stichworte
      oder Organisationen, steht sie bei passenden Einsätzen vorn.
    </p>
    <section v-if="suggestions.length && !draft" class="starters">
      <h3>Vorschläge für deinen Fuhrpark</h3>
      <div class="line">
        <button v-for="s in suggestions" :key="s.name" class="btn btn-small" :style="{ background: s.color, color: textOn(s.color) }" :disabled="busy" :title="`${describe(s.items)}: übernehmen`" @click="adopt([s])">+ {{ s.name }}</button>
        <button v-if="suggestions.length > 1" class="btn btn-small" :disabled="busy" @click="adopt(suggestions)">Alle übernehmen</button>
      </div>
    </section>
    <table v-if="game.aao.length" class="table cards" data-guide="aao-list">
      <thead><tr><th>Taste</th><th>Vorlage</th><th>Fahrzeuge</th><th /></tr></thead>
      <tbody>
        <tr v-for="(preset, index) in game.aao" :key="preset.id">
          <td data-label="Taste">{{ preset.hotkey ?? '–' }}</td>
          <td>
            <span class="chip" :style="{ background: preset.color, color: textOn(preset.color) }">{{ preset.name }}</span>
            <small v-if="preset.folder" class="muted">Gruppe {{ preset.folder }}</small>
          </td>
          <td class="main">
            {{ describe(preset.items) }}
            <small v-if="preset.words.length || preset.orgs.length" class="muted">Passt zu {{ [preset.orgs.map((o) => ORG_NAMES[o]).join(', '), preset.words.map((w) => `„${w}“`).join(', ')].filter(Boolean).join(': ') }}</small>
            <small v-if="preset.direct" class="muted">Alarmiert sofort</small>
            <small v-if="preset.source" class="muted">Folgt der Vorlage von {{ preset.source.owner }}</small>
            <label v-else class="sharing"><span class="muted">Wer darf sie nutzen?</span>
              <select class="input" :value="preset.share ?? 'none'" :disabled="busy" :aria-label="`Wer darf ${preset.name} nutzen?`" @change="share(preset, ($event.target as HTMLSelectElement).value as AaoShare)">
                <option v-for="s in sharesFor(preset.share)" :key="s" :value="s">{{ SHARES[s] }}</option>
              </select>
            </label>
          </td>
          <td class="num">
            <button class="btn btn-small" :disabled="busy || index === 0" :aria-label="`${preset.name} nach oben`" @click="move(index, -1)"><UiIcon name="up" /></button>
            <button class="btn btn-small" :disabled="busy || index === game.aao.length - 1" :aria-label="`${preset.name} nach unten`" @click="move(index, 1)"><UiIcon name="down" /></button>
            <button class="btn btn-small" :disabled="busy" :aria-label="`${preset.name} bearbeiten`" @click="edit(preset)">Bearbeiten</button>
            <button class="btn btn-small" :disabled="busy" :aria-label="`${preset.name} kopieren`" @click="edit(preset, true)">Kopieren</button>
            <button class="btn btn-small" :disabled="busy" :aria-label="`${preset.name} löschen`" @click="remove(preset.id)" @blur="deleting = undefined">
              {{ deleting === preset.id ? 'Wirklich löschen?' : 'Löschen' }}
            </button>
          </td>
        </tr>
      </tbody>
    </table>
    <p v-else class="empty" data-guide="aao-list">Du hast noch keine Vorlage.</p>

    <p v-if="!draft" class="text"><button class="btn btn-primary" data-guide="aao-new" @click="create">Neue Vorlage</button></p>
    <form v-else class="form" data-guide="aao-new" @submit.prevent="save">
      <h3>{{ draft.id ? 'Vorlage bearbeiten' : 'Neue Vorlage' }}</h3>
      <p v-if="draft.source" class="follow">
        Diese Vorlage folgt der von {{ draft.source.owner }}. Taste, Gruppe und das Verhalten beim Auswählen gehören dir, alles andere kommt von dort.
        <button type="button" class="btn btn-small" @click="draft.source = undefined">Lösen und selbst ändern</button>
      </p>
      <div class="line">
        <label class="grow">Name <input v-model="draft.name" :disabled="!!draft.source" class="input" maxlength="30" required placeholder="z. B. B2" /></label>
        <label>Taste
          <select v-model="draft.hotkey" class="input">
            <option :value="undefined">keine</option>
            <option v-for="key in 9" :key="key" :value="key" :disabled="taken.has(key)">{{ key }}{{ taken.has(key) ? ` (${taken.get(key)})` : '' }}</option>
          </select>
        </label>
        <label>Farbe <input v-model="draft.color" :disabled="!!draft.source" class="color" type="color" /></label>
        <label class="grow">Gruppe <input v-model="draft.folder" class="input" maxlength="30" list="aao-folders" placeholder="keine, z. B. Brand" /></label>
        <datalist id="aao-folders"><option v-for="f in folders" :key="f" :value="f" /></datalist>
      </div>

      <fieldset :disabled="!!draft.source">
      <h4>Fahrzeuge</h4>
      <div v-for="(row, index) in draft.rows" :key="index" class="row">
        <input v-model.number="row.count" class="input count" type="number" min="1" max="50" required aria-label="Anzahl" />
        <template v-for="(_, i) in row.choices" :key="i">
          <span v-if="i" class="muted">oder</span>
          <select v-model="row.choices[i]" class="input choice" :aria-label="i ? 'Ebenso geeignet' : 'Fahrzeugart'">
            <option v-if="!row.choices[i]" value="" disabled>Bitte wählen</option>
            <optgroup label="Funktion">
              <option v-for="role in game.vehicleRoles" :key="role.key" :value="`role:${role.key}`">{{ role.label }}</option>
            </optgroup>
            <optgroup label="Genauer Fahrzeugtyp">
              <option v-for="type in game.vehicleTypes" :key="type.key" :value="`type:${type.key}`">{{ type.shortName }}</option>
            </optgroup>
          </select>
          <button v-if="i" type="button" class="btn btn-small" aria-label="Alternative entfernen" @click="row.choices.splice(i, 1)"><UiIcon name="close" :size="11" /></button>
        </template>
        <button v-if="row.choices.length < 6" type="button" class="btn btn-small" @click="row.choices.push('')">oder …</button>
        <select v-if="stations.length > 1 || row.buildingId" v-model="row.buildingId" class="input station" aria-label="Von welcher Wache">
          <option :value="undefined">von allen Wachen</option>
          <option v-if="row.buildingId && !stations.some((b) => b.id === row.buildingId)" :value="row.buildingId">{{ stationName(row.buildingId) ?? 'abgerissene Wache' }}</option>
          <option v-for="b in stations" :key="b.id" :value="b.id">nur {{ b.name }}</option>
        </select>
        <button type="button" class="btn btn-small" :disabled="draft.rows.length === 1" aria-label="Zeile entfernen" @click="draft.rows.splice(index, 1)"><UiIcon name="close" /></button>
      </div>
      <p><button type="button" class="btn btn-small" :disabled="draft.rows.length >= 20" @click="draft.rows.push({ choices: [''], count: 1 })">Fahrzeugart hinzufügen</button></p>

      <h4>Bei welchen Einsätzen vorschlagen?</h4>
      <div class="line orgs" role="group" aria-label="Organisationen">
        <label v-for="org in orgs" :key="org" class="check"><input type="checkbox" :checked="draft.orgs.includes(org)" @change="toggleOrg(org)" /> {{ ORG_NAMES[org] }}</label>
      </div>
      <label class="words">Im Stichwort kommt vor <input v-model="draft.words" class="input" placeholder="mit Komma getrennt, z. B. Kellerbrand, Zimmerbrand" /></label>
      <p class="muted">Beides darf leer bleiben. Dann steht die Vorlage nur unter „Alle“.</p>
      </fieldset>

      <h4>Beim Auswählen</h4>
      <label class="check"><input v-model="draft.fillUp" type="checkbox" /> Nur auffüllen: Was schon ausgewählt, unterwegs oder vor Ort ist, zählt mit</label>
      <label class="check"><input v-model="draft.direct" type="checkbox" /> Sofort alarmieren, wenn alle Fahrzeuge frei sind</label>

      <template v-if="!draft.source">
        <h4>Wer darf die Vorlage nutzen?</h4>
        <div class="line orgs" role="radiogroup" aria-label="Freigabe">
          <label v-for="s in sharesFor(draft.share)" :key="s" class="check"><input v-model="draft.share" type="radio" name="aao-share" :value="s" /> {{ SHARES[s] }}</label>
        </div>
        <p class="muted">Andere können die Vorlage kopieren oder ihr folgen. Wer folgt, bekommt spätere Änderungen von selbst. Vorgaben für deine Wachen gelten nur bei dir.</p>
      </template>

      <p v-if="problem && draft.name" class="note">{{ problem }}</p>
      <div class="line">
        <button class="btn btn-primary" :disabled="busy || !!problem">Speichern</button>
        <button type="button" class="btn" @click="draft = undefined">Abbrechen</button>
      </div>
    </form>
    </template>
  </BaseDialog>
</template>

<style scoped>
.tabs { position: sticky; top: 0; z-index: 2; display: flex; gap: 2px; padding: 0 10px; overflow-x: auto; background: var(--surface-1); border-bottom: 1px solid var(--line); }
.tabs button { flex: none; padding: 11px 14px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); cursor: pointer; }
.tabs [aria-selected='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
fieldset { display: grid; gap: 10px; min-width: 0; margin: 0; padding: 0; border: 0; }
fieldset:disabled { opacity: 0.6; }
.follow { padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--brand-red); }
.sharing { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; margin-top: 6px; }
.sharing .input { min-height: 0; padding-block: 3px; }
.text { padding: 10px; }
.starters { display: grid; gap: 8px; padding: 0 10px 14px; }
.chip { padding: 2px 8px; border-radius: var(--radius); font-weight: 600; }
small { display: block; margin-top: 3px; }
.form { display: grid; gap: 10px; padding: 12px 10px; border-top: 1px solid var(--line); }
h3 { font-size: 15px; }
h4 { margin-top: 8px; color: #fff; font: 600 15px/1.2 var(--font-head); }
.line { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 8px; }
.line label:not(.check), .words { display: grid; gap: 4px; }
.orgs { gap: 6px 16px; }
.check { display: flex; align-items: center; gap: 8px; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; padding-bottom: 8px; border-bottom: 1px solid var(--line); }
.grow { flex: 1 1 180px; }
.choice { flex: 0 1 210px; min-width: 0; }
.station { flex: 0 1 190px; min-width: 0; margin-left: auto; }
.count { width: 72px; }
.note { color: var(--fms-3); }
.color { width: 60px; height: 34px; padding: 2px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--brand-black); }
@media (max-width: 700px) { .choice, .station { flex: 1 1 150px; margin-left: 0; } }
</style>
