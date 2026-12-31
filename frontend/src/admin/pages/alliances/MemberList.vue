<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatDate, formatDateTime } from '@/lib/format'
import AllianceRank from '@/components/AllianceRank.vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import MoreButton from '../../components/MoreButton.vue'
import TargetSearch from '../../components/TargetSearch.vue'
import { fits, usePart } from '../../lists'
import { useAdmin } from '../../store'
import type { AllianceDetail, Named } from '../../types'

const props = defineProps<{ alliance: AllianceDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const editable = computed(() => admin.can('ALLIANCES_MEMBERS'))
const added = ref<Named>()
/** Die Leitung wird nur über den eigenen Knopf übertragen. */
const assignable = computed(() => props.alliance.ranks.filter((r) => r.kind !== 'LEADER'))

const search = ref('')
const found = computed(() => props.alliance.members.filter((m) => fits(search.value, m.name, m.rank.name)))
const { part, rest, step, more } = usePart(() => found.value, 50, () => search.value)

async function change(success: string, action: () => Promise<unknown>) {
  const done = await admin.run(success, action)
  if (done) emit('changed')
  return done
}

async function setRank(event: Event, userId: number, previous: number) {
  const select = event.target as HTMLSelectElement
  if (!(await change('Rang geändert.', () => adminApi.setRank(userId, Number(select.value))))) select.value = String(previous)
}

async function add() {
  const player = added.value
  if (player && (await change('Mitglied aufgenommen.', () => adminApi.addMember(props.alliance.id, player.id)))) {
    added.value = undefined
  }
}
</script>

<template>
  <div class="box">
    <h2>Mitglieder ({{ alliance.members.length }})</h2>
    <form v-if="editable" class="actions" @submit.prevent="add">
      <TargetSearch v-model="added" kind="players" label="Spieler aufnehmen" />
      <button class="btn" :disabled="!added">Hinzufügen</button>
      <span class="muted">Wer schon in einem anderen Verbund ist, wechselt.</span>
    </form>
    <input v-if="alliance.members.length > 8" v-model="search" class="input find" type="search" placeholder="Name oder Rang" aria-label="Mitglieder suchen" />
    <div class="scroll">
      <table class="table">
        <thead><tr><th>Name</th><th>Rang</th><th>Beigetreten</th><th>Zuletzt online</th><th><span class="sr-only">Aktionen</span></th></tr></thead>
        <tbody>
          <tr v-for="member in part" :key="member.id">
            <td>
              <button v-if="admin.can('PLAYERS_VIEW')" type="button" class="link" @click="admin.go('spieler', member.id)">{{ member.name }}</button>
              <template v-else>{{ member.name }}</template>
            </td>
            <td>
              <select
                v-if="editable && member.rank.kind !== 'LEADER'" class="input rank" :value="member.rank.id"
                :aria-label="`Rang von ${member.name}`" @change="setRank($event, member.id, member.rank.id)"
              >
                <option v-for="rank in assignable" :key="rank.id" :value="rank.id">{{ rank.name }}</option>
              </select>
              <AllianceRank v-else :rank="member.rank" />
            </td>
            <td>{{ formatDate(member.joinedAt) }}</td>
            <td>{{ member.lastSeen ? formatDateTime(member.lastSeen) : '–' }}</td>
            <td>
              <div v-if="editable && member.rank.kind !== 'LEADER'" class="actions">
                <ConfirmButton
                  small title="Leitung übertragen" :text="`${member.name} übernimmt die Leitung. Die bisherige Leitung bekommt den Rang „${alliance.ranks[1]?.name}“.`"
                  @confirm="change('Leitung übertragen.', () => adminApi.setRank(member.id, alliance.ranks[0]!.id))"
                >Leitung übertragen</ConfirmButton>
                <ConfirmButton
                  small title="Entfernen" :text="`${member.name} aus dem Verbund entfernen?`"
                  @confirm="change('Mitglied entfernt.', () => adminApi.removeMember(member.id))"
                >Entfernen</ConfirmButton>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="!found.length" class="empty">Kein Mitglied passt zur Suche.</p>
    <MoreButton :rest="rest" :step="step" @more="more" />
  </div>
</template>

<style scoped>
.find { max-width: 260px; }
.rank { width: auto; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
</style>
