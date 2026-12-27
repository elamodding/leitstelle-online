<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useFriends } from '@/friends'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatRelative } from '@/lib/format'
import type { Friend } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import RankMark from './RankMark.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const friends = useFriends()
const name = ref('')
const busy = ref(false)
onMounted(() => void friends.load())
const groups = computed(() => [
  { state: 'INCOMING', title: 'Möchten mit dir befreundet sein' },
  { state: 'FRIEND', title: 'Freunde' },
  { state: 'OUTGOING', title: 'Offene Anfragen von dir' },
].map((g) => ({ ...g, list: friends.list?.filter((f) => f.state === g.state) ?? [] })).filter((g) => g.list.length))

async function act(action: () => Promise<Friend[]>) {
  busy.value = true
  const ok = await friends.change(action)
  busy.value = false
  return ok
}
async function ask() {
  const wanted = name.value.trim()
  if (!wanted || !await act(() => api.askFriend(wanted))) return
  name.value = ''
  game.toast(`Anfrage an ${wanted} geschickt`, 'success')
}
function remove(friend: Friend) {
  if (friend.state === 'FRIEND' && !confirm(`Freundschaft mit ${friend.name} beenden?`)) return
  void act(() => api.unfriend(friend.userId))
}
</script>

<template>
  <BaseDialog title="Freunde" @close="emit('close')">
    <div class="body">
      <form @submit.prevent="ask">
        <label for="friend-name">Spieler hinzufügen</label>
        <div class="row"><input id="friend-name" v-model="name" class="input" maxlength="60" autocomplete="off" placeholder="Name im Spiel" /><button class="btn btn-primary" :disabled="busy || !name.trim()">Anfragen</button></div>
      </form>
      <section v-for="g in groups" :key="g.state">
        <h3>{{ g.title }} <span class="muted">{{ g.list.length }}</span></h3>
        <ul>
          <li v-for="f in g.list" :key="f.userId">
            <i :class="{ on: f.online }" aria-hidden="true" />
            <button class="link name" @click="game.dialog = { kind: 'player', id: f.userId }">{{ f.name }}</button>
            <RankMark :points="f.points" /><span v-if="f.alliance" class="muted">[{{ f.alliance }}]</span>
            <span class="muted push">{{ f.online ? 'online' : f.lastSeen ? formatRelative(f.lastSeen, game.now) : '' }}</span>
            <button v-if="f.state === 'INCOMING'" class="btn btn-small btn-primary" :disabled="busy" @click="act(() => api.befriend(f.userId))">Annehmen</button>
            <button class="btn btn-small" :disabled="busy" :aria-label="`${f.name}: ${f.state === 'INCOMING' ? 'ablehnen' : 'entfernen'}`" @click="remove(f)">{{ f.state === 'INCOMING' ? 'Ablehnen' : f.state === 'OUTGOING' ? 'Zurückziehen' : 'Entfernen' }}</button>
          </li>
        </ul>
      </section>
      <p v-if="friends.list && !groups.length" class="empty">Noch niemand auf der Liste. Freunde müssen nicht in deinem Verbund sein.</p>
      <p class="muted">Freunde sehen, ob du online bist, außer du hast das unter „Einstellungen“ abgeschaltet.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body, section { display: grid; gap: 12px; }
.body { padding: 18px; gap: 18px; }
form { display: grid; gap: 5px; }
label { font-weight: 600; }
.row { display: flex; gap: 8px; }
.row .input { flex: 1; min-width: 0; }
h3 { font-size: 17px; }
ul { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 8px; padding: 8px 10px; background: var(--surface-2); border-radius: var(--radius); }
.name { color: #fff; font-weight: 600; overflow-wrap: anywhere; }
.push { margin-left: auto; font-size: 13px; }
i { width: 8px; height: 8px; border-radius: 50%; background: var(--border); }
.on { background: #58b368; }
</style>
