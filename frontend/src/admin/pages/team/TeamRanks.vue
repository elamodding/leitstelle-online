<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { inkOn } from '@/lib/ranks'
import { adminApi } from '../../api'
import { rightsByArea, setArea, switchRight } from '../../permissions'
import { byArea } from '../../staff'
import { useAdmin } from '../../store'
import type { Permission, PermissionInfo, Role, Team } from '../../types'
import { useUnsaved } from '../../unsaved'

/** Ränge des Teams: links die Liste, rechts Name, Farbe und Rechte des gewählten. */
const props = defineProps<{ team: Team; reload: () => Promise<void> }>()
const admin = useAdmin()
const selected = ref<Role>('MODERATOR')
const name = ref('')
const color = ref('')
const permissions = ref<Permission[]>([])
const busy = ref(false)
const areas = computed(() => byArea(props.team.ranks))
const current = computed(() => props.team.ranks.find((r) => r.role === selected.value))
const members = (role: Role) => props.team.members.filter((m) => m.role === role).length
const fixed = computed(() => selected.value === 'OWNER')
const granted = computed(() => props.team.roles[selected.value] ?? [])
const lookChanged = computed(() => name.value.trim() !== current.value?.name || color.value.toUpperCase() !== current.value?.color)
const rightsChanged = computed(() => !fixed.value
  && (permissions.value.length !== granted.value.length || permissions.value.some((p) => !granted.value.includes(p))))
const groups = computed(() => rightsByArea(props.team.permissions))
const chosen = (list: PermissionInfo[]) => list.filter((p) => permissions.value.includes(p.key)).length
useUnsaved(() => lookChanged.value || rightsChanged.value)

function reset() {
  name.value = current.value?.name ?? ''
  color.value = current.value?.color ?? '#000000'
  permissions.value = [...granted.value]
}
watch(selected, reset, { immediate: true })

function choose(role: Role) {
  if (role !== selected.value && admin.mayLeave()) selected.value = role
}

async function save() {
  const role = selected.value
  busy.value = true
  let done = true
  if (lookChanged.value) done = await admin.run('Name und Farbe gespeichert', () => adminApi.saveStaffRank(role, { name: name.value.trim(), color: color.value }))
  if (done && rightsChanged.value) done = await admin.run(`Rechte gespeichert: ${name.value.trim()}`, () => adminApi.savePermissions(role, permissions.value))
  if (done) {
    await props.reload()
    reset()
  }
  busy.value = false
}
</script>

<template>
  <h2>Teamränge und Rechte</h2>
  <p class="muted">
    Oben steht der höchste Rang, in jedem Bereich die Leitung. Wer Spieler verwaltet, kommt nur an Konten mit niedrigerem Rang heran. Namen und Farben gelten auch im Spiel und auf Discord.
  </p>
  <div class="ranks">
    <div class="areas">
      <section v-for="a in areas" :key="a.name">
        <h3 class="muted">{{ a.name }}</h3>
        <ul>
          <li v-for="r in a.ranks" :key="r.role">
            <button type="button" :aria-pressed="r.role === selected" @click="choose(r.role)">
              <span class="staff" :style="{ background: r.color, color: inkOn(r.color) }">{{ r.name }}</span>
              <span class="muted">{{ members(r.role) || '' }}</span>
            </button>
          </li>
        </ul>
      </section>
    </div>
    <form v-if="current" class="box" @submit.prevent="save">
      <div class="fields">
        <label class="field">Name <input v-model="name" class="input" maxlength="40" required /></label>
        <label class="field">Farbe <input v-model="color" class="input" type="color" /></label>
      </div>
      <p v-if="fixed" class="muted">Der Owner hat immer alle Rechte.</p>
      <template v-else>
        <p class="muted">{{ permissions.length }} von {{ team.permissions.length }} Rechten. Eingerückte Rechte erlauben das Ändern. Setzt du dort einen Haken, kommt das Ansehen von selbst dazu.</p>
        <fieldset v-for="g in groups" :key="g.area">
          <legend>{{ g.area }} <span class="muted">{{ chosen(g.list) }} von {{ g.list.length }}</span></legend>
          <div class="actions">
            <button type="button" class="btn btn-small" :aria-label="`${g.area}: alle Rechte`" @click="permissions = setArea(permissions, g.list, g.list.map((p) => p.key))">Alle</button>
            <button v-if="g.view.length" type="button" class="btn btn-small" :aria-label="`${g.area}: nur ansehen`" @click="permissions = setArea(permissions, g.list, g.view)">Nur ansehen</button>
            <button type="button" class="btn btn-small" :aria-label="`${g.area}: keine Rechte`" @click="permissions = setArea(permissions, g.list, [])">Keine</button>
          </div>
          <label v-for="p in g.list" :key="p.key" class="right" :class="{ sub: p.needs }">
            <input type="checkbox" :checked="permissions.includes(p.key)" @change="permissions = switchRight(permissions, team.permissions, p, ($event.target as HTMLInputElement).checked)" />
            <span>{{ p.label }}<small v-if="p.hint" class="muted">{{ p.hint }}</small></span>
          </label>
        </fieldset>
      </template>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || !(lookChanged || rightsChanged) || !name.trim()">Speichern</button>
        <button type="button" class="btn" :disabled="busy || !(lookChanged || rightsChanged)" @click="reset">Verwerfen</button>
        <span v-if="rightsChanged && members(selected)" class="muted">Neue Rechte melden alle Mitglieder dieses Rangs ab.</span>
      </div>
    </form>
  </div>
</template>

<style scoped>
.ranks { display: grid; grid-template-columns: minmax(230px, 300px) minmax(0, 1fr); gap: 14px; align-items: start; }
.areas { display: grid; gap: 12px; }
h3 { margin: 0 0 4px; font-size: 13px; }
ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--line); border-radius: var(--radius); overflow: hidden; }
li button { display: flex; justify-content: space-between; align-items: center; gap: 8px; width: 100%; padding: 7px 10px; background: var(--surface-2); border: 0; border-left: 3px solid transparent; text-align: left; }
li button:hover { background: var(--surface-3); }
li button[aria-pressed='true'] { border-color: var(--accent); background: var(--surface-3); }
.staff { padding: 0 7px; border-radius: var(--radius); font-size: 12px; font-weight: 600; line-height: 20px; }
fieldset { display: grid; gap: 6px; min-width: 0; margin: 0; padding: 8px 12px 12px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 4px; color: #fff; font-weight: 600; }
legend span { margin-left: 4px; font-weight: 400; }
.right { display: flex; align-items: start; gap: 8px; }
.right input { flex: none; margin-top: 3px; }
.right small { display: block; }
.sub { margin-left: 26px; }
@media (max-width: 760px) { .ranks { grid-template-columns: minmax(0, 1fr); } }
</style>
