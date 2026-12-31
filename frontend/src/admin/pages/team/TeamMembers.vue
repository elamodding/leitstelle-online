<script setup lang="ts">
import { reactive } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RankOptions from '../../components/RankOptions.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { Role, Team } from '../../types'

defineProps<{ members: Team['members'] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
/** Gewählte, noch nicht gespeicherte Rollen je Mitglied. */
const drafts = reactive(new Map<number, Role>())

async function save(id: number) {
  const role = drafts.get(id)
  if (role && (await admin.run('Teamrang geändert', () => adminApi.setRole(id, role)))) {
    drafts.delete(id)
    emit('changed')
  }
}

async function reset(id: number) {
  if (await admin.run('Zweiter Faktor zurückgesetzt', () => adminApi.resetSecondFactor(id))) emit('changed')
}
async function remove(id: number) {
  if (await admin.run('Konto gelöscht', () => adminApi.deletePlayer(id))) emit('changed')
}
async function forget(id: number) {
  if (await admin.run('Gemerkte Geräte abgemeldet', () => adminApi.forgetDevicesOf(id))) emit('changed')
}
</script>

<template>
  <h2>Mitglieder</h2>
  <p class="muted">Wer das Team nur verlässt, bekommt den Teamrang „Spieler (aus dem Team)“ und spielt normal weiter. „Konto löschen“ entfernt das ganze Konto.</p>
  <div class="scroll">
    <table class="table">
      <thead><tr><th>Name</th><th>Teamrang</th><th>2FA</th><th>Zuletzt aktiv</th><th>Aktionen</th></tr></thead>
      <tbody>
        <tr v-for="member in members" :key="member.id">
          <td><button type="button" class="link" @click="admin.go('spieler', member.id)">{{ member.name }}</button></td>
          <td>
            <select
              class="input role" :value="drafts.get(member.id) ?? member.role" :disabled="member.id === admin.session?.id"
              :aria-label="`Teamrang von ${member.name}`" @change="drafts.set(member.id, ($event.target as HTMLSelectElement).value as Role)"
            >
              <option value="PLAYER">Spieler (aus dem Team)</option>
              <RankOptions />
            </select>
          </td>
          <td><span class="tag" :class="{ 'tag-good': member.secondFactor }">{{ member.secondFactor ? 'eingerichtet' : 'fehlt' }}</span> <span v-if="member.devices" class="muted">{{ member.devices === 1 ? '1 Gerät gemerkt' : `${member.devices} Geräte gemerkt` }}</span></td>
          <td>{{ member.lastSeen ? formatStamp(member.lastSeen) : '–' }}</td>
          <td>
            <div class="actions">
              <ConfirmButton
                small title="Teamrang ändern" :text="`Teamrang von „${member.name}“ auf ${admin.roleName(drafts.get(member.id) ?? member.role)} ändern?`"
                :disabled="!drafts.has(member.id) || drafts.get(member.id) === member.role" @confirm="save(member.id)"
              >
                Rang ändern
              </ConfirmButton>
              <ConfirmButton small title="2FA zurücksetzen" :text="`Zweiten Faktor von „${member.name}“ zurücksetzen?`" :disabled="!member.secondFactor" @confirm="reset(member.id)">2FA zurücksetzen</ConfirmButton>
              <ConfirmButton v-if="member.devices" small title="Geräte abmelden" :text="`„${member.name}“ wird überall abgemeldet und braucht danach auf jedem Gerät wieder einen Code. Abmelden?`" @confirm="forget(member.id)">Geräte abmelden</ConfirmButton>
              <ConfirmButton
                v-if="member.id !== admin.session?.id" small title="Konto löschen" :word="member.name"
                :text="`Konto „${member.name}“ endgültig löschen, mit allen Gebäuden, Fahrzeugen und Daten? Soll nur der Teamrang weg, wähle beim Teamrang „Spieler (aus dem Team)“. Dann bleibt das Spielkonto.`"
                @confirm="remove(member.id)"
              >Konto löschen</ConfirmButton>
            </div>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.role { width: auto; padding: 3px 6px; }
</style>
