<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { api } from '@/lib/api'
import { formatDate, formatNumber } from '@/lib/format'
import type { AllianceSummary, OwnRequest } from '@/lib/types'

/** Ansicht ohne Verbund: Einladungen und Bewerbungen, Suche und Gründung. */
const game = useGame()
const { busy, run, update } = useAllianceAction()

const invitations = computed(() => game.allianceRequests.filter((r) => r.kind === 'INVITATION'))
const applications = computed(() => game.allianceRequests.filter((r) => r.kind === 'APPLICATION'))
const requestFor = (id: number) => game.allianceRequests.find((r) => r.allianceId === id)

const setRequests = (data: OwnRequest[]) => game.apply({ type: 'alliance.requests', at: '', data })
const join = (id: number) => update(() => api.joinAlliance(id))
const withdraw = (id: number) => run(async () => setRequests(await api.withdrawRequest(id)))

const query = ref('')
const results = ref<AllianceSummary[]>()
let request = 0
let timer: ReturnType<typeof setTimeout> | undefined

async function search() {
  const current = ++request
  const found = await game.attempt(() => api.searchAlliances(query.value.trim()))
  if (current === request && found) results.value = found
}
watch(query, () => {
  clearTimeout(timer)
  timer = setTimeout(() => void search(), 300)
})
onMounted(search)
onUnmounted(() => {
  clearTimeout(timer)
  request++
})

/** Verbund, für den gerade eine Bewerbung geschrieben wird. */
const applyingTo = ref<number>()
const text = ref('')

function openApplication(id: number) {
  applyingTo.value = id
  text.value = ''
}

async function send(id: number) {
  if (await run(async () => setRequests(await api.applyToAlliance(id, text.value.trim())))) {
    applyingTo.value = undefined
    game.toast('Bewerbung abgeschickt', 'success')
  }
}

const founding = ref({ name: '', tag: '', description: '' })
const affordable = computed(() => (game.me?.credits ?? 0) >= game.limits.foundingCost)

async function found() {
  const { name, tag, description } = founding.value
  if (await update(() => api.foundAlliance(name.trim(), tag.trim(), description.trim()))) {
    game.toast(`Verbund ${name.trim()} gegründet`, 'success')
  }
}
</script>

<template>
  <div class="pane">
    <p>Im Verbund teilt ihr Einsätze, baut gemeinsame Gebäude, startet Großlagen und chattet miteinander.</p>

    <template v-if="invitations.length">
      <h3>Einladungen</h3>
      <div v-for="item in invitations" :key="item.allianceId" class="card row">
        <span><strong>{{ item.name }}</strong> [{{ item.tag }}] <span class="muted">vom {{ formatDate(item.createdAt) }}</span></span>
        <button class="btn btn-small btn-primary push" :disabled="busy" :aria-label="`Einladung von ${item.name} annehmen`" @click="join(item.allianceId)">Annehmen</button>
        <button class="btn btn-small" :disabled="busy" :aria-label="`Einladung von ${item.name} ablehnen`" @click="withdraw(item.allianceId)">Ablehnen</button>
      </div>
    </template>

    <template v-if="applications.length">
      <h3>Deine Bewerbungen</h3>
      <div v-for="item in applications" :key="item.allianceId" class="card row">
        <span><strong>{{ item.name }}</strong> [{{ item.tag }}] <span class="muted">vom {{ formatDate(item.createdAt) }}</span></span>
        <button class="btn btn-small push" :disabled="busy" :aria-label="`Bewerbung bei ${item.name} zurückziehen`" @click="withdraw(item.allianceId)">Zurückziehen</button>
      </div>
    </template>

    <h3>Verbund suchen</h3>
    <input v-model="query" class="input" type="search" placeholder="Name oder Kürzel" aria-label="Verbund suchen" />
    <div v-for="item in results" :key="item.id" class="card">
      <div class="row">
        <strong>{{ item.name }}</strong> <span class="muted">[{{ item.tag }}]</span>
        <template v-if="requestFor(item.id)">
          <button v-if="requestFor(item.id)?.kind === 'INVITATION'" class="btn btn-small btn-primary push" :disabled="busy" @click="join(item.id)">Einladung annehmen</button>
          <span v-else class="muted push">Bewerbung läuft</span>
        </template>
        <span v-else-if="item.members >= game.limits.maxMembers" class="muted push">Voll</span>
        <button v-else-if="applyingTo !== item.id" class="btn btn-small push" :aria-label="`Bei ${item.name} bewerben`" @click="openApplication(item.id)">Bewerben</button>
      </div>
      <p class="muted">
        {{ item.members }} von {{ game.limits.maxMembers }} Mitgliedern · Leitung: {{ item.leader ?? '–' }} · Abgabe {{ item.taxPercent }} %
      </p>
      <p v-if="item.description" class="multiline">{{ item.description }}</p>
      <form v-if="applyingTo === item.id && !requestFor(item.id)" class="form" @submit.prevent="send(item.id)">
        <textarea v-model="text" class="input" rows="3" maxlength="500" placeholder="Stell dich kurz vor" :aria-label="`Bewerbungstext an ${item.name}`" />
        <div class="row">
          <button class="btn btn-small btn-primary" :disabled="busy">Bewerbung senden</button>
          <button type="button" class="btn btn-small" @click="applyingTo = undefined">Abbrechen</button>
        </div>
      </form>
    </div>
    <p v-if="results && !results.length" class="empty">Kein Verbund gefunden.</p>

    <h3>Verbund gründen</h3>
    <form class="card form" @submit.prevent="found">
      <label class="field">Name <input v-model="founding.name" class="input" required minlength="3" maxlength="40" /></label>
      <label class="field">Kürzel <input v-model="founding.tag" class="input" required pattern="[\p{L}\p{N}]{2,6}" maxlength="6" title="2 bis 6 Buchstaben oder Ziffern" /></label>
      <label class="field">Beschreibung <textarea v-model="founding.description" class="input" rows="3" maxlength="1000" /></label>
      <p>
        Die Gründung kostet <strong>{{ formatNumber(game.limits.foundingCost) }} Credits</strong>.
        Dein Guthaben: {{ formatNumber(game.me?.credits ?? 0) }} Credits.
      </p>
      <div><button class="btn btn-primary" :disabled="busy || !affordable">Verbund gründen</button></div>
    </form>
  </div>
</template>

<style scoped>
.push { margin-left: auto; }
.form { display: grid; gap: 8px; }
</style>
