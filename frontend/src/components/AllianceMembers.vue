<script setup lang="ts">
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { isAbove, rankLabel, RANKS } from '@/lib/alliance'
import { api } from '@/lib/api'
import { formatDate, formatRelative } from '@/lib/format'
import type { AllianceMember, Rank } from '@/lib/types'
import RankMark from './RankMark.vue'

const game = useGame()
const { busy, run, update } = useAllianceAction()

/** Ränge ändern und entfernen geht nur bei anderen, die unter dem eigenen Rang stehen. */
const below = (member: AllianceMember) =>
  !!game.alliance && !game.isMine({ userId: member.id }) && isAbove(game.alliance.rank, member.rank)
const offered = () => RANKS.filter((r) => game.alliance && isAbove(game.alliance.rank, r))

async function changeRank(member: AllianceMember, event: Event) {
  const select = event.target as HTMLSelectElement
  // Scheitert die Änderung, zeigt das Feld wieder den alten Rang.
  if (!await update(() => api.setRank(member.id, select.value as Rank))) select.value = member.rank
}

async function handOver(member: AllianceMember) {
  if (!confirm(`Die Leitung an ${member.name} übergeben? Du wirst selbst Co-Leitung.`)) return
  await update(() => api.setRank(member.id, 'LEADER'))
}

async function remove(member: AllianceMember) {
  if (!confirm(`${member.name} wirklich aus dem Verbund entfernen?`)) return
  if (await run(() => api.removeMember(member.id))) game.toast(`${member.name} wurde entfernt.`)
}
</script>

<template>
  <div v-if="game.alliance" class="pane">
    <p class="muted">{{ game.alliance.members.length }} von {{ game.limits.maxMembers }} Mitgliedern</p>
    <div class="scroll">
      <table class="table cards">
        <thead><tr><th>Name</th><th>Im Verbund</th><th>Dabei seit</th><th>Zuletzt online</th><th /></tr></thead>
        <tbody>
          <tr v-for="member in game.alliance.members" :key="member.id">
            <td class="main"><strong>{{ member.name }}</strong> <RankMark :points="member.rankPoints" :staff="member.staff" named /></td>
            <td>
              <select
                v-if="game.can('RANKS') && below(member)" class="input rank" :value="member.rank" :disabled="busy"
                :aria-label="`Rang von ${member.name}`" @change="changeRank(member, $event)"
              >
                <option v-for="rank in offered()" :key="rank" :value="rank">{{ rankLabel(rank) }}</option>
              </select>
              <template v-else>{{ rankLabel(member.rank) }}</template>
            </td>
            <td data-label="Seit">{{ formatDate(member.joinedAt) }}</td>
            <td data-label="Online">{{ game.isMine({ userId: member.id }) ? 'jetzt' : formatRelative(member.lastSeen, game.now) }}</td>
            <td class="num">
              <button
                v-if="!game.isMine({ userId: member.id })" class="btn btn-small" :aria-label="`Profil von ${member.name} melden`"
                @click="game.dialog = { kind: 'report', id: member.id, name: member.name }"
              >
                Melden
              </button>
              <button
                v-if="game.alliance.rank === 'LEADER' && !game.isMine({ userId: member.id })" class="btn btn-small" :disabled="busy"
                :aria-label="`Leitung an ${member.name} übergeben`" @click="handOver(member)"
              >
                Leitung übergeben
              </button>
              <button
                v-if="game.can('MEMBERS') && below(member)" class="btn btn-small" :disabled="busy"
                :aria-label="`${member.name} entfernen`" @click="remove(member)"
              >
                Entfernen
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<style scoped>
.rank { width: auto; padding: 2px 6px; }
td .btn + .btn { margin-left: 4px; }
</style>
