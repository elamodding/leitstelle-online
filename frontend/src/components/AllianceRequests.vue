<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { api } from '@/lib/api'
import { formatDate } from '@/lib/format'

const game = useGame()
const { busy, update } = useAllianceAction()
const applications = computed(() => game.alliance?.requests.filter((r) => r.kind === 'APPLICATION') ?? [])
const invitations = computed(() => game.alliance?.requests.filter((r) => r.kind === 'INVITATION') ?? [])
const name = ref('')

async function invite() {
  const player = name.value.trim()
  if (!player || !await update(() => api.invite(player))) return
  name.value = ''
  game.toast(`Einladung an ${player} verschickt`, 'success')
}
</script>

<template>
  <div class="pane">
    <h3>Bewerbungen</h3>
    <div v-for="item in applications" :key="item.userId" class="card">
      <div class="row">
        <strong>{{ item.name }}</strong> <span class="muted">vom {{ formatDate(item.createdAt) }}</span>
        <button class="btn btn-small btn-primary push" :disabled="busy" :aria-label="`Bewerbung von ${item.name} annehmen`" @click="update(() => api.acceptRequest(item.userId))">Annehmen</button>
        <button class="btn btn-small" :disabled="busy" :aria-label="`Bewerbung von ${item.name} ablehnen`" @click="update(() => api.rejectRequest(item.userId))">Ablehnen</button>
      </div>
      <p v-if="item.message" class="multiline">{{ item.message }}</p>
    </div>
    <p v-if="!applications.length" class="muted">Keine offenen Bewerbungen.</p>

    <h3>Spieler einladen</h3>
    <form class="row" @submit.prevent="invite">
      <input v-model="name" class="input name" required placeholder="Spielername" aria-label="Spielername" />
      <button class="btn btn-primary" :disabled="busy">Einladen</button>
    </form>

    <h3>Offene Einladungen</h3>
    <div v-for="item in invitations" :key="item.userId" class="card row">
      <strong>{{ item.name }}</strong> <span class="muted">vom {{ formatDate(item.createdAt) }}</span>
      <button class="btn btn-small push" :disabled="busy" :aria-label="`Einladung an ${item.name} zurückziehen`" @click="update(() => api.rejectRequest(item.userId))">Zurückziehen</button>
    </div>
    <p v-if="!invitations.length" class="muted">Keine offenen Einladungen.</p>
  </div>
</template>

<style scoped>
.push { margin-left: auto; }
.name { width: auto; flex: 1 1 180px; }
</style>
