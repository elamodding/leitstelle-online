<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { ClinicGroup, ClinicOverview } from '@/lib/types'

/** Klinikgruppen: mehrere Häuser unter einem Namen. */
const props = defineProps<{ clinics: ClinicOverview[] }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const groups = ref<ClinicGroup[]>([])
const busy = ref(false)
/** Offenes Formular, ohne `id` für eine neue Gruppe. */
const form = ref<{ id?: number; name: string; alliance: boolean; clinics: number[] }>()
const leaving = ref<number>()

const load = async () => { groups.value = (await game.attempt(api.clinicGroups)) ?? groups.value }
// Auch wenn das Team oder jemand aus dem Verbund etwas ändert
watch(() => props.clinics.map((c) => `${c.id}:${c.group ?? ''}`).join(), () => { if (!busy.value) void load() }, { immediate: true })

/** Häuser, die der Spieler leiten darf, eigene oder die des Verbunds. */
const mine = (alliance: boolean) => props.clinics.filter((c) => c.alliance === alliance && c.mayManage)
const kinds = computed(() => [false, true].filter((a) => mine(a).length >= 2))
const nameOf = (id: number) => props.clinics.find((c) => c.id === id)?.name
const mayChange = (g: ClinicGroup) => g.clinics.some((id) => props.clinics.find((c) => c.id === id)?.mayManage)
const groupOf = (id: number) => groups.value.find((g) => g.clinics.includes(id) && g.id !== form.value?.id)

async function run(action: () => Promise<ClinicGroup[]>) {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  if (!result) return void load()
  groups.value = result
  form.value = undefined
  leaving.value = undefined
  emit('changed')
}
const save = () => run(() => api.saveClinicGroup(form.value!.id, form.value!.name, form.value!.clinics.filter((id) => nameOf(id))))
</script>

<template>
  <section v-if="game.limits.clinicGroupMax" class="groups">
    <h3>Klinikgruppen</h3>
    <p class="muted">Verbinde mehrere Kliniken unter einem gemeinsamen Namen. Sie leihen sich gegenseitig die Krankenwagen und verlegen Patienten zuerst untereinander.
      Jedes weitere Haus bringt {{ game.limits.clinicGroupWalkIns }} % mehr Patienten, die von selbst kommen, und {{ game.limits.clinicGroupSpeed }} % schnellere Behandlung, gezählt werden bis zu {{ game.limits.clinicGroupMax }} weitere Häuser.</p>
    <ul v-if="groups.length">
      <li v-for="g in groups" :key="g.id">
        <span class="who"><strong>{{ g.name }}</strong><small>{{ g.allianceId ? 'Verbund · ' : '' }}{{ g.clinics.map(nameOf).filter(Boolean).join(', ') }}</small></span>
        <template v-if="mayChange(g)">
          <template v-if="leaving === g.id"><span>Gruppe auflösen? Die Kliniken bleiben.</span>
            <button class="btn btn-small btn-primary" :disabled="busy" @click="run(() => api.dissolveClinicGroup(g.id))">Auflösen</button>
            <button class="btn btn-small" @click="leaving = undefined">Behalten</button></template>
          <template v-else><button class="btn btn-small" @click="form = { id: g.id, name: g.name, alliance: !!g.allianceId, clinics: [...g.clinics] }">Ändern</button>
            <button class="btn btn-small" @click="leaving = g.id">Auflösen</button></template>
        </template>
      </li>
    </ul>
    <form v-if="form" @submit.prevent="save">
      <label class="field">Name der Gruppe <input v-model="form.name" class="input" required minlength="3" maxlength="50" /></label>
      <p v-if="!form.id && kinds.length > 1" class="kinds"><label v-for="a in kinds" :key="String(a)"><input v-model="form.alliance" type="radio" :value="a" @change="form.clinics = []" /> {{ a ? 'Kliniken des Verbunds' : 'Eigene Kliniken' }}</label></p>
      <fieldset><legend>Kliniken</legend>
        <label v-for="c in mine(form.alliance)" :key="c.id"><input v-model="form.clinics" type="checkbox" :value="c.id" /> {{ c.name }}<small v-if="groupOf(c.id)">wechselt aus: {{ groupOf(c.id)!.name }}</small></label>
      </fieldset>
      <p class="actions"><button class="btn btn-primary" :disabled="busy || form.clinics.length < 2 || form.name.trim().length < 3">{{ form.id ? 'Speichern' : 'Gruppe gründen' }}</button>
        <button type="button" class="btn" @click="form = undefined">Abbrechen</button><small v-if="form.clinics.length < 2">Wähle mindestens zwei Kliniken.</small></p>
    </form>
    <button v-else-if="kinds.length" class="btn start" @click="form = { name: '', alliance: kinds[0]!, clinics: [] }">Klinikgruppe gründen</button>
    <p v-else-if="!groups.length" class="muted">Dafür brauchst du mindestens zwei Kliniken.</p>
  </section>
</template>

<style scoped>
.groups { display: grid; gap: 10px; padding: 12px 14px 14px; border: 1px solid var(--line); border-radius: var(--radius); }
h3 { font-size: 16px; }
p { margin: 0; }
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; padding: 8px 12px; border-radius: var(--radius); background: var(--surface-3); }
.who { flex: 1 1 220px; min-width: 0; overflow-wrap: anywhere; }
small { display: block; color: var(--text-muted); font-size: 12px; }
form { display: grid; gap: 10px; padding: 12px; border: 1px solid var(--line); border-radius: var(--radius); }
fieldset { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 230px), 1fr)); gap: 6px 14px; max-height: 260px; margin: 0; padding: 8px 12px; overflow: auto; border: 1px solid var(--line); border-radius: var(--radius); }
.kinds, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; }
.start { justify-self: start; }
</style>
