<script setup lang="ts">
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { isAbove } from '@/lib/alliance'
import { api } from '@/lib/api'
import { formatDate, formatRelative } from '@/lib/format'
import type { AllianceMember, RankDraft } from '@/lib/types'
import { computed, ref } from 'vue'
import AllianceRank from './AllianceRank.vue'
import RankEditor from './RankEditor.vue'
import RankMark from './RankMark.vue'

const game = useGame()
const { busy, run, update } = useAllianceAction()

/** Ränge ändern und entfernen geht nur bei anderen, die unter dem eigenen Rang stehen. */
const below = (member: AllianceMember) =>
  !!game.alliance && !game.isMine({ userId: member.id }) && isAbove(game.alliance.rank, member.rank)
const offered = () => game.alliance?.ranks.filter((r) => game.alliance && isAbove(game.alliance.rank, r)) ?? []
const leading = computed(() => game.alliance?.rank.kind === 'LEADER')
const editing = ref(false)

async function saveRanks(ranks: RankDraft[], known: number[]) {
  if (!await update(() => api.saveRanks(ranks, known))) return
  editing.value = false
  game.toast('Ränge gespeichert', 'success')
}

async function changeRank(member: AllianceMember, event: Event) {
  const select = event.target as HTMLSelectElement
  // Scheitert die Änderung, zeigt das Feld wieder den alten Rang.
  if (!await update(() => api.setRank(member.id, Number(select.value)))) select.value = String(member.rank.id)
}

async function handOver(member: AllianceMember) {
  const [first, second] = game.alliance?.ranks ?? []
  if (!first || !second || !confirm(`Die Leitung an ${member.name} übergeben? Du bekommst selbst den Rang „${second.name}“.`)) return
  await update(() => api.setRank(member.id, first.id))
}

async function remove(member: AllianceMember) {
  if (!confirm(`${member.name} wirklich aus dem Verbund entfernen?`)) return
  if (await run(() => api.removeMember(member.id))) game.toast(`${member.name} wurde entfernt.`)
}

async function leave() {
  const me = game.me
  if (!me || !confirm(`Wirklich aus dem Verbund ${game.alliance?.name} austreten?`)) return
  if (await run(() => api.removeMember(me.id))) game.toast('Du hast den Verbund verlassen.')
}

async function dissolve() {
  if (!confirm(`Verbund ${game.alliance?.name} wirklich auflösen? Kasse, Verbundsgebäude und Chat gehen unwiderruflich verloren.`)) return
  if (await run(() => api.dissolveAlliance())) game.toast('Der Verbund wurde aufgelöst.')
}
</script>

<template>
  <div v-if="game.alliance" class="pane">
    <div class="row">
      <h3>Ränge</h3>
      <button v-if="leading && !editing" class="btn btn-small push" @click="editing = true">Ränge bearbeiten</button>
    </div>
    <RankEditor v-if="leading && editing" :ranks="game.alliance.ranks" :members="game.alliance.members" :busy="busy" @save="saveRanks" @close="editing = false" />
    <ul v-else class="ranks"><li v-for="rank in game.alliance.ranks" :key="rank.id"><AllianceRank :rank="rank" rights /></li></ul>

    <h3>Mitglieder <span class="muted">{{ game.alliance.members.length }} von {{ game.limits.maxMembers }}</span></h3>
    <div class="scroll">
      <table class="table cards">
        <thead><tr><th>Name</th><th>Im Verbund</th><th>Dabei seit</th><th>Zuletzt online</th><th /></tr></thead>
        <tbody>
          <tr v-for="member in game.alliance.members" :key="member.id">
            <td class="main"><button class="link" :title="`Profil von ${member.name}`" @click="game.dialog = { kind: 'player', id: member.id }"><strong>{{ member.name }}</strong></button> <RankMark :points="member.rankPoints" :staff="member.staff" named /></td>
            <td>
              <select
                v-if="game.can('RANKS') && below(member)" class="input rank" :value="member.rank.id" :disabled="busy"
                :aria-label="`Rang von ${member.name}`" @change="changeRank(member, $event)"
              >
                <option v-for="rank in offered()" :key="rank.id" :value="rank.id">{{ rank.name }}</option>
              </select>
              <AllianceRank v-else :rank="member.rank" />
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
                v-if="leading && !game.isMine({ userId: member.id })" class="btn btn-small" :disabled="busy"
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

    <h3>Mitgliedschaft</h3>
    <template v-if="leading">
      <p class="muted">Als Leitung kannst du erst austreten, wenn du die Leitung an ein anderes Mitglied übergeben hast.</p>
      <div><button class="btn" :disabled="busy" @click="dissolve">Verbund auflösen</button></div>
    </template>
    <div v-else><button class="btn" :disabled="busy" @click="leave">Aus dem Verbund austreten</button></div>
  </div>
</template>

<style scoped>
.rank { width: auto; padding: 2px 6px; }
td .btn + .btn { margin-left: 4px; }
.push { margin-left: auto; }
h3 .muted { font: 400 14px var(--font-body); }
.ranks { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
</style>
