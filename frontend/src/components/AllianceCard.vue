<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { api } from '@/lib/api'
import type { AllianceSummary } from '@/lib/types'
import AllianceHeader from './AllianceHeader.vue'

/** Ein Verbund zum Beitreten: Bewerbung schreiben oder Einladung annehmen. `open` zeigt die Bewerbung gleich. */
const props = defineProps<{ item: AllianceSummary; open?: boolean }>()
const game = useGame()
const { busy, run, update } = useAllianceAction()
const request = computed(() => game.allianceRequests.find((r) => r.allianceId === props.item.id))
const writing = ref(props.open)
const text = ref('')

function write() {
  text.value = ''
  writing.value = true
}
async function send() {
  const { id } = props.item
  if (await run(async () => game.apply({ type: 'alliance.requests', at: '', data: await api.applyToAlliance(id, text.value.trim()) }))) {
    writing.value = false
    game.toast('Bewerbung abgeschickt', 'success')
  }
}
</script>

<template>
  <div class="card">
    <AllianceHeader :item="item">
      <span v-if="game.alliance" class="muted push">{{ game.alliance.id === item.id ? 'Dein Verbund' : '' }}</span>
      <button v-else-if="request?.kind === 'INVITATION'" class="btn btn-small btn-primary push" :disabled="busy" @click="update(() => api.joinAlliance(item.id))">Einladung annehmen</button>
      <span v-else-if="request" class="muted push">Bewerbung läuft</span>
      <span v-else-if="item.members >= game.limits.maxMembers" class="muted push">Voll</span>
      <span v-else-if="!item.applications" class="muted push">Nimmt gerade keine Bewerbungen an</span>
      <button v-else-if="!writing" class="btn btn-small push" :aria-label="`Bei ${item.name} bewerben`" @click="write">Bewerben</button>
    </AllianceHeader>
    <p class="muted">
      {{ item.members }} von {{ game.limits.maxMembers }} Mitgliedern · Leitung: {{ item.leader ?? '–' }} · Abgabe {{ item.taxPercent }} %
    </p>
    <p v-if="item.description" class="multiline">{{ item.description }}</p>
    <form v-if="writing && item.applications && !request && !game.alliance && item.members < game.limits.maxMembers" class="form" @submit.prevent="send">
      <textarea v-model="text" class="input" rows="3" maxlength="500" placeholder="Stell dich kurz vor" :aria-label="`Bewerbungstext an ${item.name}`" />
      <div class="row">
        <button class="btn btn-small btn-primary" :disabled="busy">Bewerbung senden</button>
        <button type="button" class="btn btn-small" @click="writing = false">Abbrechen</button>
      </div>
    </form>
  </div>
</template>

<style scoped>
.push { margin-left: auto; }
.form { display: grid; gap: 8px; }
</style>
