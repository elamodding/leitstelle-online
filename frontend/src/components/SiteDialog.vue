<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { useSites } from '@/lists'
import BaseDialog from './BaseDialog.vue'

/** Ein vorgemerkter Bauplatz. */
const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const sites = useSites()
const site = computed(() => sites.data?.find((s) => s.id === props.id))
// Im anderen Fenster gelöscht: Ein unsichtbarer Dialog hielte sonst das Neuladen nach einem Update auf.
watch(() => !!sites.data && !site.value, (gone) => gone && emit('close'), { immediate: true })
const type = computed(() => game.buildingType.get(site.value?.typeId ?? 0))
const name = ref(site.value?.name ?? '')
const busy = ref(false)
const price = computed(() => (type.value ? game.buildingPrice(type.value, false) : 0))

async function rename() {
  const s = site.value
  if (!s || !name.value.trim()) return
  busy.value = true
  if (await sites.change(() => api.changeSite(s.id, name.value.trim(), s.lat, s.lon))) game.toast('Name gespeichert', 'success')
  busy.value = false
}
async function remove() {
  busy.value = true
  const done = await sites.change(() => api.removeSite(props.id))
  busy.value = false
  if (done) emit('close')
}
function build() {
  const s = site.value
  if (!s || !type.value) return
  emit('close')
  game.placing = { kind: 'building', name: s.name, type: type.value, alliance: false, site: { id: s.id, lat: s.lat, lon: s.lon } }
}
</script>

<template>
  <BaseDialog v-if="site && type" :title="`Geplant: ${site.name}`" @close="emit('close')">
    <div class="body">
      <p>{{ type.name }} für <strong>{{ formatNumber(price) }} Credits</strong>. Dein Guthaben: {{ formatNumber(game.funds) }} Credits.</p>
      <p class="muted">Diesen Bauplatz siehst nur du. Auf der Karte kannst du ihn mit der Maus oder dem Finger verschieben.</p>
      <form @submit.prevent="rename">
        <label>Name <input v-model="name" class="input" maxlength="60" /></label>
        <button class="btn" :disabled="busy || !name.trim() || name.trim() === site.name">Umbenennen</button>
      </form>
    </div>
    <template #footer>
      <button class="btn" :disabled="busy" @click="remove">Vormerkung entfernen</button>
      <button class="btn btn-primary" :disabled="busy || !type.active" @click="build">Hier bauen …</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 14px; padding: 18px; }
form { display: flex; flex-wrap: wrap; align-items: end; gap: 8px; }
label { display: grid; flex: 1 1 220px; gap: 5px; font-weight: 600; }
.input { font-weight: 400; }
</style>
