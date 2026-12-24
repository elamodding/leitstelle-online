<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '../api'
import TargetSearch from '../components/TargetSearch.vue'
import { ROLE_LABEL, useAdmin } from '../store'
import type { Named, Role, Team } from '../types'
import NewMember from './team/NewMember.vue'
import TeamMembers from './team/TeamMembers.vue'
import TeamMatrix from './team/TeamMatrix.vue'

const STAFF: Role[] = ['SUPPORT', 'CONTENT_EDITOR', 'MODERATOR', 'ADMIN', 'OWNER']
const admin = useAdmin()
const team = ref<Team>()
const player = ref<Named>()
const role = ref<Role>('SUPPORT')
const busy = ref(false)

async function load() {
  const result = await admin.attempt(adminApi.team)
  if (result) team.value = result
}
onMounted(load)

async function assign() {
  const target = player.value
  if (!target) return
  busy.value = true
  if (await admin.run('Rolle vergeben', () => adminApi.setRole(target.id, role.value))) {
    player.value = undefined
    await load()
  }
  busy.value = false
}
</script>

<template>
  <section class="page">
    <div class="page-head"><h1>Team und Rechte</h1></div>
    <template v-if="admin.isOwner && team">
      <div class="boxes">
        <form class="box" @submit.prevent="assign">
          <h2>Vorhandenem Spieler eine Rolle geben</h2>
          <div class="fields">
            <TargetSearch v-model="player" kind="players" label="Spieler" />
            <label class="field">Rolle
              <select v-model="role" class="input"><option v-for="r in STAFF" :key="r" :value="r">{{ ROLE_LABEL[r] }}</option></select>
            </label>
          </div>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !player || player.id === admin.session?.id">Vergeben</button></div>
        </form>
        <NewMember :roles="STAFF" @changed="load" />
      </div>
      <TeamMembers :members="team.members" @changed="load" />
      <TeamMatrix :team="team" :reload="load" />
    </template>
  </section>
</template>
