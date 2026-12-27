<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useFriends } from '@/friends'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDate, formatNumber } from '@/lib/format'
import { highestMedals } from '@/lib/medals'
import type { PlayerCard } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import MedalBadge from './MedalBadge.vue'
import RankMark from './RankMark.vue'

const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const friends = useFriends()
const card = ref<PlayerCard>()
const failed = ref(false)
const busy = ref(false)
watch(() => props.id, async (id) => {
  card.value = undefined
  failed.value = false
  const found = await game.attempt(() => api.player(id))
  if (id !== props.id) return
  card.value = found
  failed.value = !found
}, { immediate: true })

/** Von jeder Auszeichnung nur die höchste Stufe, sonst füllten die Stufen das ganze Profil. */
const medals = computed(() => highestMedals(card.value?.medals ?? []))
const own = computed(() => props.id === game.me?.id)
const friend = computed(() => friends.of(props.id))
const LABEL = { FRIEND: 'Freundschaft beenden', OUTGOING: 'Anfrage zurückziehen', INCOMING: 'Anfrage ablehnen' }
async function change(add: boolean) {
  if (!add && friend.value?.state === 'FRIEND' && !confirm(`Freundschaft mit ${card.value?.name} beenden?`)) return
  busy.value = true
  await friends.change(() => (add ? api.befriend(props.id) : api.unfriend(props.id)))
  busy.value = false
}
</script>

<template>
  <BaseDialog :title="card?.name ?? 'Spieler'" @close="emit('close')">
    <div class="body">
      <p v-if="failed" class="empty">Dieses Profil gibt es nicht.</p>
      <p v-else-if="!card" class="empty">Wird geladen.</p>
      <template v-else>
        <p class="row">
          <RankMark :points="card.points" :staff="card.staff" named />
          <span v-if="card.online !== undefined" :class="card.online ? 'online' : 'muted'">{{ card.online ? 'gerade online' : 'nicht online' }}</span>
          <span v-if="card.alliance">{{ card.alliance }} [{{ card.allianceTag }}]</span>
        </p>
        <dl>
          <div><dt>Dabei seit</dt><dd>{{ formatDate(card.since) }}</dd></div>
          <div><dt>Einsätze</dt><dd>{{ formatNumber(card.missions) }}</dd></div>
          <div><dt>Gebäude</dt><dd>{{ formatNumber(card.buildings) }}</dd></div>
          <div><dt>Fahrzeuge</dt><dd>{{ formatNumber(card.vehicles) }}</dd></div>
        </dl>
        <section v-if="game.has('medals')">
          <h3>Auszeichnungen <span class="muted">{{ card.medals.length }}</span></h3>
          <ul v-if="card.medals.length">
            <li v-for="m in medals" :key="m.medal.key" :title="`${m.medal.text}, ${formatDate(m.earnedAt)}`"><MedalBadge :medal="m.medal" :size="56" /><span>{{ m.medal.name }}</span></li>
          </ul>
          <p v-else class="muted">Noch keine.</p>
          <button v-if="own" class="btn btn-small" @click="game.dialog = { kind: 'medals' }">Was noch fehlt</button>
        </section>
      </template>
    </div>
    <template v-if="card && !own" #footer>
      <button class="btn" @click="game.dialog = { kind: 'report', id: card.id, name: card.name }">Melden</button>
      <template v-if="friends.available">
        <button v-if="friend" class="btn" :disabled="busy" @click="change(false)">{{ LABEL[friend.state] }}</button>
        <button v-if="!friend || friend.state === 'INCOMING'" class="btn btn-primary" :disabled="busy" @click="change(true)">{{ friend ? 'Anfrage annehmen' : 'Als Freund hinzufügen' }}</button>
      </template>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 16px; padding: 18px; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; }
.online { color: #69db7c; }
dl { display: grid; grid-template-columns: repeat(auto-fit, minmax(110px, 1fr)); gap: 8px; margin: 0; }
dl div { padding: 8px 10px; background: var(--surface-2); border-radius: var(--radius); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; color: #fff; font-size: 17px; font-weight: 600; }
section { display: grid; justify-items: start; gap: 10px; }
h3 { font-size: 17px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(104px, 1fr)); gap: 12px 8px; width: 100%; margin: 0; padding: 0; list-style: none; }
li { display: grid; justify-items: center; align-content: start; gap: 4px; font-size: 13px; line-height: 1.25; text-align: center; hyphens: auto; }
</style>
