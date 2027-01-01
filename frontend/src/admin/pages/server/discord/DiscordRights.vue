<script setup lang="ts">
import { computed } from 'vue'
import { joinRole, LINES, ROLE_GROUPS, splitRole } from '../../../discord'
import type { DiscordOptions, DiscordState } from '../../../types'

/** Namen, Farben und Rechte der Rollen. */
const form = defineModel<DiscordOptions>({ required: true })
defineProps<{ rights: DiscordState['rights']; grants: string[] }>()
const COLUMNS = [
  { key: 'everyone', label: 'Alle' }, { key: 'support', label: 'Ränge mit Ticketrecht' }, { key: 'mod', label: 'Moderatoren' }, { key: 'lead', label: 'Leitung und Admins' },
]
const picks = computed({ get: () => LINES.text(form.value.roles), set: (text) => { form.value.roles = LINES.list(text) } })

function rename(key: string, part: { name?: string; color?: string }) {
  form.value.roleNames[key] = joinRole({ ...splitRole(form.value.roleNames[key] ?? ''), ...part })
}
function toggle(role: string, right: string) {
  const now = form.value.rights[role] ?? []
  form.value.rights[role] = now.includes(right) ? now.filter((r) => r !== right) : [...now, right]
}
const value = (event: Event) => (event.target as HTMLInputElement).value
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Feste Rollen</h2>
      <p class="muted">Von oben nach unten, so stehen sie auch auf Discord. Überschriften trennen die Gruppen in der Rollenliste und im Profil.</p>
      <template v-for="group in ROLE_GROUPS" :key="group.label">
        <h3>{{ group.label }}</h3>
        <div v-for="role in group.roles" :key="role.key" class="role">
          <label class="field">{{ role.label }} <input class="input" maxlength="100" required :value="splitRole(form.roleNames[role.key] ?? '').name" @input="rename(role.key, { name: value($event) })" /></label>
          <input class="input color" type="color" :aria-label="`Farbe für ${role.label}`" :value="splitRole(form.roleNames[role.key] ?? '').color" @input="rename(role.key, { color: value($event) })" />
        </div>
      </template>
      <p class="muted">„Nicht verknüpft“ und die Überschriften hat jeder von selbst, die des Teams nur, wer einen Teamrang hat, und die der Rechte nur, wer eine Rolle darunter trägt. Seine eigene Rolle gibt sich der Bot, sobald er auf dem Server „Administrator“ ist. Damit sie ganz oben steht, zieh in Discord die Rolle, die er beim Einladen bekommen hat, an die Spitze.</p>
      <p class="muted">Die Rollen für Ränge legt der Bot selbst an und hält sie aktuell: die der Spieler nach „Ränge“, die des Teams nach „Team und Rechte“. Die Ränge der Spieler haben auf Discord keine Rechte, die der Teamränge stellst du rechts unter „Rechte“ ein.</p>
      <h3>Rollen zur Wahl</h3>
      <label class="field">Eine je Zeile, dahinter auf Wunsch eine Farbe wie #E53935 <textarea v-model.lazy="picks" class="input" rows="7" /></label>
      <p class="muted">Diese Rollen gibt sich jeder selbst. Sie haben nie Rechte.</p>
    </section>
    <section class="box">
      <h2>Rollen für einzelne Rechte</h2>
      <label class="check"><input v-model="form.rightRoles" type="checkbox" /> Je Recht eine eigene Rolle anlegen</label>
      <p class="muted">Jede dieser Rollen gibt genau ein Recht, so bekommt zum Beispiel jemand nur „Bannen“ dazu. Der Bot legt sie an, vergeben tust du sie in Discord von Hand am Mitglied. Sie stehen unter den Teamrängen und über den Spielern: „Bannen“, „Kicken“ und „Muten“ wirken damit gegen Spieler, nicht gegen das Team.</p>
      <ul class="grants"><li v-for="name in grants" :key="name">{{ name }}</li></ul>
      <p class="warn">„Alle Rechte“ ist der volle Administrator, und mit „Rollen verwalten“ kann jemand alle Rollen vergeben, die darunter stehen, auch „Bannen“. Gib beides nur Leuten, denen du den ganzen Server anvertraust. Mit „Kanäle verwalten“ gilt jemand für den Bot als Teil des Teams: Die automatische Moderation greift nicht mehr, und sichtbare Tickets lassen sich übernehmen und schließen. Auch „Nachrichten löschen“ nimmt von der automatischen Moderation aus.</p>
      <p class="muted">Diese Rollen hängen nicht am Spielkonto: Verlässt jemand das Team, nimmst du sie in Discord selbst wieder weg. Löschst du eine, bleibt sie weg, bis du „Gestaltung und Rechte anwenden“ startest. Ein vollständiger Neuaufbau legt sie neu an, danach vergibst du sie noch einmal. Schaltest du sie hier ab, legt der Bot keine mehr an, vorhandene löschst du in Discord.</p>
    </section>
    <section class="box">
      <h2>Rechte</h2>
      <p class="muted">Die Rechte hängen direkt an den Teamrängen. „Ränge mit Ticketrecht“ sind alle übrigen, die unter „Team und Rechte“ Tickets lesen dürfen. Alle anderen Teamränge sehen die Teamkanäle, haben aber keine weiteren Rechte. Was „Alle“ dürfen, darf auch das Team. „Administrator“ und das Verwalten von Rollen und Kanälen stehen hier nicht, denn wer das hat, kann sich alles andere selbst nehmen. Dafür gibt es die Rollen für einzelne Rechte.</p>
      <div class="table-wrap">
        <table class="table">
          <thead><tr><th>Recht</th><th v-for="c in COLUMNS" :key="c.key">{{ c.label }}</th></tr></thead>
          <tbody>
            <tr v-for="r in rights" :key="r.key">
              <td>{{ r.label }}</td>
              <td v-for="c in COLUMNS" :key="c.key">
                <input
                  v-if="c.key !== 'everyone' || !r.team" type="checkbox" :aria-label="`${r.label} für ${c.label}`"
                  :checked="form.rights[c.key]?.includes(r.key) || (c.key !== 'everyone' && form.rights.everyone?.includes(r.key))"
                  :disabled="c.key !== 'everyone' && form.rights.everyone?.includes(r.key)" @change="toggle(c.key, r.key)"
                />
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
  <p class="muted">Die Rollen für einzelne Rechte legt der Bot nach dem Speichern von selbst an. Alles andere auf dieser Seite gilt auf Discord erst nach „Gestaltung und Rechte anwenden“ unter „Bot und Aufbau“.</p>
</template>

<style scoped>
.role { display: grid; grid-template-columns: 1fr auto; gap: 0.5rem; align-items: end; margin-bottom: 0.5rem; }
.warn { padding: 0.5rem 0.75rem; border-left: 3px solid var(--brand-red); background: var(--surface-2); }
.grants { columns: 2 12rem; margin: 0.5rem 0; padding: 0; list-style: none; }
.grants li { padding: 0.1rem 0; break-inside: avoid; }
.color { width: 3.5rem; padding: 2px; }
.table td:not(:first-child), .table th:not(:first-child) { text-align: center; }
</style>
