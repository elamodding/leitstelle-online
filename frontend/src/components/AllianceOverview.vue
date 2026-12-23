<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { rankLabel } from '@/lib/alliance'
import { api } from '@/lib/api'
import { formatDate, formatNumber } from '@/lib/format'

const game = useGame()
const { busy, run, update } = useAllianceAction()
const alliance = computed(() => game.alliance)
const leader = computed(() => alliance.value?.members.find((m) => m.rank === 'LEADER')?.name)

/** Entwürfe entstehen erst beim Bearbeiten, damit Live-Änderungen die Eingabe nicht überschreiben. */
const notice = ref<string>()
const profile = ref<{ name: string; tag: string; description: string; rules: string }>()

function editProfile() {
  if (!alliance.value) return
  const { name, tag, description, rules } = alliance.value
  profile.value = { name, tag, description, rules }
}

async function saveNotice() {
  const text = notice.value?.trim() ?? ''
  if (await update(() => api.saveNotice(text))) notice.value = undefined
}

async function saveProfile() {
  const draft = profile.value
  if (draft && await update(() => api.saveAllianceProfile(draft))) profile.value = undefined
}

async function leave() {
  const me = game.me
  if (!me || !confirm(`Wirklich aus dem Verbund ${alliance.value?.name} austreten?`)) return
  if (await run(() => api.removeMember(me.id))) game.toast('Du hast den Verbund verlassen.')
}

async function dissolve() {
  if (!confirm(`Verbund ${alliance.value?.name} wirklich auflösen? Kasse, Verbundsgebäude und Chat gehen unwiderruflich verloren.`)) return
  if (await run(() => api.dissolveAlliance())) game.toast('Der Verbund wurde aufgelöst.')
}
</script>

<template>
  <div v-if="alliance" class="pane">
    <p class="muted">
      {{ alliance.members.length }} von {{ game.limits.maxMembers }} Mitgliedern · Leitung: {{ leader ?? '–' }} ·
      Dein Rang: {{ rankLabel(alliance.rank) }} · Kasse: {{ formatNumber(alliance.treasury) }} Credits ·
      Abgabe {{ alliance.taxPercent }} % · gegründet am {{ formatDate(alliance.createdAt) }}
    </p>

    <h3>Mitteilung der Leitung</h3>
    <form v-if="notice !== undefined && game.can('NOTICE')" class="card" @submit.prevent="saveNotice">
      <textarea v-model="notice" class="input" rows="3" maxlength="500" aria-label="Mitteilung der Leitung" />
      <div class="row">
        <button class="btn btn-small btn-primary" :disabled="busy">Mitteilung speichern</button>
        <button type="button" class="btn btn-small" @click="notice = undefined">Abbrechen</button>
      </div>
    </form>
    <template v-else>
      <p v-if="alliance.notice" class="card multiline">{{ alliance.notice }}</p>
      <p v-else class="muted">Keine Mitteilung.</p>
      <div v-if="game.can('NOTICE')"><button class="btn btn-small" @click="notice = alliance.notice">Mitteilung bearbeiten</button></div>
    </template>

    <h3>Beschreibung</h3>
    <form v-if="profile && game.can('PROFILE')" class="card" @submit.prevent="saveProfile">
      <label class="field">Name <input v-model="profile.name" class="input" required minlength="3" maxlength="40" /></label>
      <label class="field">Kürzel <input v-model="profile.tag" class="input" required pattern="[\p{L}\p{N}]{2,6}" maxlength="6" title="2 bis 6 Buchstaben oder Ziffern" /></label>
      <label class="field">Beschreibung <textarea v-model="profile.description" class="input" rows="4" maxlength="1000" /></label>
      <label class="field">Regeln <textarea v-model="profile.rules" class="input" rows="8" maxlength="4000" /></label>
      <div class="row">
        <button class="btn btn-small btn-primary" :disabled="busy">Profil speichern</button>
        <button type="button" class="btn btn-small" @click="profile = undefined">Abbrechen</button>
      </div>
    </form>
    <template v-else>
      <p v-if="alliance.description" class="multiline">{{ alliance.description }}</p>
      <p v-else class="muted">Keine Beschreibung.</p>
      <div v-if="game.can('PROFILE')"><button class="btn btn-small" @click="editProfile">Profil und Regeln bearbeiten</button></div>
    </template>

    <div class="leave">
      <template v-if="alliance.rank === 'LEADER'">
        <p class="muted">Als Leitung kannst du erst austreten, wenn du unter „Mitglieder und Ränge“ die Leitung übergeben hast.</p>
        <button class="btn" :disabled="busy" @click="dissolve">Verbund auflösen</button>
      </template>
      <button v-else class="btn" :disabled="busy" @click="leave">Aus dem Verbund austreten</button>
    </div>
  </div>
</template>

<style scoped>
.leave { display: grid; gap: 8px; justify-items: start; padding-top: 14px; border-top: 1px solid var(--line); }
</style>
