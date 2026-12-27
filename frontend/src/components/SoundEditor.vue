<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { ORG_NAMES } from '@/lib/orgs'
import { mergeSounds, PLACES, type SoundState } from '@/lib/soundpack'
import type { OwnSoundPack, SharedSoundPack, SoundContent } from '@/lib/types'
import { previewFile, soundDrafts, useSounds } from '@/sounds'
import SoundMaker from './SoundMaker.vue'

/** Bearbeitet ein Soundpack, das eigene oder das eines anderen, an dem man mitarbeitet. */
const props = defineProps<{ pack: OwnSoundPack | SharedSoundPack }>()
const emit = defineEmits<{ back: [] }>()
const dirty = defineModel<boolean>('dirty', { required: true })
type Part = keyof SoundContent

const game = useGame()
const { overview, busy, filesFor, load, run } = useSounds()
const copy = <T,>(value: T) => JSON.parse(JSON.stringify(value)) as T
const stand = (p: OwnSoundPack | SharedSoundPack) => copy({ name: p.name, description: p.description, content: p.content, updatedAt: p.updatedAt })
const draft = soundDrafts.get(props.pack.id)
/** Stand auf dem Server, auf dem die Änderungen hier beruhen. */
const base: SoundState & { updatedAt: string } = draft?.base ?? stand(props.pack)
const name = ref(draft?.name ?? props.pack.name)
const description = ref(draft?.description ?? props.pack.description)
const content = ref<SoundContent>(draft?.content ?? copy(props.pack.content))
const state = (): SoundState => ({ name: name.value, description: description.value, content: content.value })
if (draft) dirty.value = true
let quiet = false
watch([name, description, content], () => {
  if (quiet) return
  dirty.value = true
  soundDrafts.set(props.pack.id, { ...state(), base })
}, { deep: true, flush: 'sync' })

const files = computed(() => filesFor(props.pack.id))
const type = ref('')
const vehicleName = (key: string) => game.vehicleTypes.find((t) => t.key === key)?.name ?? key
const groups = computed(() => [
  ...PLACES.map((g) => ({ label: g.label, part: 'sounds' as Part, rows: g.places })),
  { label: 'Hörner einzelner Fahrzeuge', part: 'horns' as Part, rows: Object.keys(content.value.horns).map((key) => ({ key, label: vehicleName(key), hint: undefined })) },
])
/** Hubschrauber und Boote haben kein Horn. */
const vehicles = computed(() => Object.entries(ORG_NAMES).map(([org, label]) => ({
  label, types: game.vehicleTypes.filter((t) => t.org === org && t.active && !content.value.horns[t.key] && !['helicopter', 'boat'].includes(t.icon)),
})).filter((g) => g.types.length))

const making = ref<{ part: Part; key: string; label: string }>()
const nameOf = (part: Part, key: string) => files.value.find((f) => f.id === content.value[part][key]?.file)?.name
function set(part: Part, key: string, file: string) {
  const { [key]: old, ...rest } = content.value[part]
  content.value = { ...content.value, [part]: file ? { ...rest, [key]: { file, volume: old?.volume ?? 100 } } : rest }
}
function setVolume(part: Part, key: string, volume: number) {
  const sound = content.value[part][key]
  if (sound) content.value = { ...content.value, [part]: { ...content.value[part], [key]: { ...sound, volume } } }
}
function made(id: string) {
  const { part, key } = making.value!
  set(part, key, id)
  making.value = undefined
  if (part === 'horns') type.value = ''
}
const listen = (part: Part, key: string) => {
  const sound = content.value[part][key]
  if (sound) void game.attempt(() => previewFile(sound.file, sound.volume))
}

/** Übernimmt einen Stand vom Server, ohne ihn als Änderung zu zählen. */
function show(next: SoundState) {
  quiet = true
  Object.assign(base, stand(current()))
  ;[name.value, description.value, content.value] = [next.name, next.description, copy(next.content)]
  quiet = false
}
const current = () => [...overview.value?.packs ?? [], ...overview.value?.shared ?? []].find((p) => p.id === props.pack.id) ?? props.pack

async function save() {
  // Hat inzwischen jemand anderes gespeichert, kommen beide Änderungen zusammen.
  if (!await load()) return
  const theirs = current()
  if (theirs.updatedAt !== base.updatedAt) {
    const merged = mergeSounds(base, copy(state()), theirs)
    const usable = new Set(files.value.map((f) => f.id))
    for (const part of ['sounds', 'horns'] as const) merged.content[part] = Object.fromEntries(Object.entries(merged.content[part]).filter(([, s]) => usable.has(s.file)))
    show(merged)
    soundDrafts.set(props.pack.id, { ...state(), base })
  }
  const sent = copy(state())
  const text = { name: sent.name.trim(), description: sent.description.trim(), content: sent.content, base: base.updatedAt }
  if (!await run(() => api.saveSoundPack(props.pack.id, text))) return
  // Was während des Speicherns dazukam, bleibt offen.
  const done = JSON.stringify(state()) === JSON.stringify(sent)
  const saved = stand(current())
  show(done ? saved : mergeSounds(sent, copy(state()), saved))
  if (done) {
    soundDrafts.delete(props.pack.id)
    dirty.value = false
  } else {
    soundDrafts.set(props.pack.id, { ...state(), base })
  }
  game.toast('Soundpack gespeichert', 'success')
}
</script>

<template>
  <div class="editor">
    <div class="head">
      <button class="btn" @click="emit('back')">Zurück</button>
      <input v-model="name" class="input" maxlength="40" aria-label="Name des Packs" />
      <button class="btn btn-primary" :disabled="busy || !dirty || !name.trim()" @click="save">Speichern</button>
    </div>
    <label class="about">Beschreibung für die Galerie <input v-model="description" class="input" maxlength="300" placeholder="Was ist das Besondere daran?" /></label>
    <section v-for="g in groups" :key="g.label">
      <h3>{{ g.label }}</h3>
      <ul>
        <li v-for="p in g.rows" :key="p.key" :class="{ own: content[g.part][p.key] }">
          <div class="name"><strong>{{ p.label }}</strong><small v-if="p.hint" class="muted">{{ p.hint }}</small></div>
          <select class="input" :aria-label="`Ton für ${p.label}`" :value="content[g.part][p.key]?.file ?? ''" @change="set(g.part, p.key, ($event.target as HTMLSelectElement).value)">
            <option value="">{{ g.part === 'horns' ? 'Entfernen' : 'wie im Spiel' }}</option>
            <option v-if="content[g.part][p.key] && !nameOf(g.part, p.key)" :value="content[g.part][p.key]!.file">Nicht mehr vorhanden</option>
            <option v-for="f in files" :key="f.id" :value="f.id">{{ f.name }}</option>
          </select>
          <button class="btn btn-small" @click="making = { part: g.part, key: p.key, label: p.label }">Neuer Ton</button>
          <template v-if="content[g.part][p.key]">
            <label class="level">Lautstärke {{ content[g.part][p.key]!.volume }} %
              <input type="range" min="10" max="200" step="5" :value="content[g.part][p.key]!.volume" @input="setVolume(g.part, p.key, Number(($event.target as HTMLInputElement).value))" /></label>
            <button class="btn btn-small" :aria-label="`${p.label} anhören`" @click="listen(g.part, p.key)">Anhören</button>
          </template>
        </li>
      </ul>
      <form v-if="g.part === 'horns'" class="add" @submit.prevent="making = { part: 'horns', key: type, label: vehicleName(type) }">
        <select v-model="type" class="input" required aria-label="Fahrzeugtyp">
          <option value="" disabled>Fahrzeugtyp wählen …</option>
          <optgroup v-for="v in vehicles" :key="v.label" :label="v.label"><option v-for="t in v.types" :key="t.key" :value="t.key">{{ t.name }}</option></optgroup>
        </select>
        <select class="input" :disabled="!type || !files.length" aria-label="Vorhandenen Ton verwenden" value="" @change="set('horns', type, ($event.target as HTMLSelectElement).value); type = ''">
          <option value="" disabled>vorhandenen Ton verwenden …</option>
          <option v-for="f in files" :key="f.id" :value="f.id">{{ f.name }}</option>
        </select>
        <button class="btn" :disabled="!type">Neuer Ton</button>
      </form>
    </section>
    <SoundMaker v-if="making" :title="`Neuer Ton: ${making.label}`" :pack="pack.id" @close="making = undefined" @made="made" />
  </div>
</template>

<style scoped>
.editor { display: grid; gap: 16px; padding: 14px; }
.head { position: sticky; top: 0; z-index: 2; display: flex; flex-wrap: wrap; gap: 8px; padding: 8px 0; background: var(--surface-1); }
.head .input { flex: 1; min-width: 140px; }
.about { display: grid; gap: 5px; }
ul { display: grid; gap: 6px; margin: 8px 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 9px 11px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
li.own { border-left: 3px solid var(--accent); }
.name { flex: 1 1 210px; }
.name small { display: block; }
li .input { width: 210px; max-width: 100%; }
.level { display: grid; gap: 2px; width: 150px; font-size: 12px; }
.level input { width: 100%; accent-color: var(--accent); }
.add { display: flex; flex-wrap: wrap; gap: 8px; }
.add .input { width: 250px; max-width: 100%; }
</style>
