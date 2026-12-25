<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../api'
import TargetSearch from '../components/TargetSearch.vue'
import { useAdmin } from '../store'
import type { Named, Role, Team } from '../types'
import NewMember from './team/NewMember.vue'
import TeamMembers from './team/TeamMembers.vue'
import TeamRanks from './team/TeamRanks.vue'

const admin = useAdmin()
const staff = computed(() => admin.roles.map((r) => r.role))
const team = ref<Team>()
const player = ref<Named>()
const role = ref<Role>('SUPPORT')
const busy = ref(false)

async function load() {
  const result = await admin.attempt(adminApi.team)
  if (!result) return
  team.value = result
  admin.patch({ staffRanks: result.ranks })
}
onMounted(load)

async function assign() {
  const target = player.value
  if (!target) return
  busy.value = true
  if (await admin.run('Teamrang vergeben', () => adminApi.setRole(target.id, role.value))) {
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
          <h2>Vorhandenem Spieler einen Teamrang geben</h2>
          <div class="fields">
            <TargetSearch v-model="player" kind="players" label="Spieler" />
            <label class="field">Teamrang
              <select v-model="role" class="input"><option v-for="r in staff" :key="r" :value="r">{{ admin.roleName(r) }}</option></select>
            </label>
          </div>
          <div class="actions"><button class="btn btn-primary" :disabled="busy || !player || player.id === admin.session?.id">Vergeben</button></div>
        </form>
        <NewMember :roles="staff" @changed="load" />
      </div>
      <TeamMembers :members="team.members" @changed="load" />
      <TeamRanks :team="team" :reload="load" />
    </template>
  </section>
</template>
