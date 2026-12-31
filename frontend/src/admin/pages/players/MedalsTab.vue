<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import MedalBadge from '@/components/MedalBadge.vue'
import { formatDate } from '@/lib/format'
import type { EarnedMedal, Medal } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'

/** Auszeichnungen eines Spielers: ansehen, verleihen, zurücknehmen. */
const props = defineProps<{ detail: PlayerDetail }>()
const admin = useAdmin()
const all = ref<Medal[]>([])
const earned = ref<EarnedMedal[]>()
const chosen = ref('')
const busy = ref(false)
const id = computed(() => props.detail.account.id)
const search = ref('')
/** Die des Teams zuerst, die verleiht nichts und niemand sonst. */
const free = computed(() => all.value.filter((m) => !earned.value?.some((e) => e.medal.key === m.key) && m.name.toLowerCase().includes(search.value.trim().toLowerCase()))
  .sort((a, b) => Number(b.metric === 'MANUAL') - Number(a.metric === 'MANUAL')))
watch(free, () => { if (!free.value.some((m) => m.key === chosen.value)) chosen.value = '' })

onMounted(async () => {
  const [plan, list] = await Promise.all([admin.attempt(adminApi.medals), admin.attempt(() => adminApi.playerMedals(id.value))])
  all.value = plan?.medals ?? []
  earned.value = list
})
async function change(text: string, action: () => Promise<EarnedMedal[]>) {
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (!result) return
  earned.value = result
  chosen.value = ''
  admin.notify(text)
}
</script>

<template>
  <section class="box">
    <h2>Auszeichnungen</h2>
    <form v-if="admin.can('BOOSTERS_GIVE')" class="actions" @submit.prevent="change('Auszeichnung verliehen', () => adminApi.giveMedal(id, chosen))">
      <input v-model="search" class="input" type="search" placeholder="Suchen" aria-label="Auszeichnungen durchsuchen" />
      <select v-model="chosen" class="input" aria-label="Auszeichnung"><option value="" disabled>{{ free.length ? 'Auszeichnung wählen' : 'Keine gefunden' }}</option><option v-for="m in free" :key="m.key" :value="m.key">{{ m.name }}</option></select>
      <button class="btn btn-primary" :disabled="busy || !chosen">Verleihen</button>
    </form>
    <p v-if="admin.can('BOOSTERS_GIVE')" class="muted">Der Spieler bekommt sofort eine Meldung und die Credits der Auszeichnung.</p>
    <ul v-if="earned?.length">
      <li v-for="m in earned" :key="m.medal.key">
        <MedalBadge :medal="m.medal" :size="44" />
        <div><strong>{{ m.medal.name }}</strong><br /><span class="muted">{{ formatDate(m.earnedAt) }}</span></div>
        <ConfirmButton v-if="admin.can('BOOSTERS_GIVE')" small title="Zurücknehmen" text="Die Auszeichnung verschwindet aus dem Profil. Die Credits bleiben dem Spieler. Hat er das Ziel erreicht, verleiht das Spiel sie von selbst wieder." :disabled="busy" @confirm="change('Auszeichnung zurückgenommen', () => adminApi.takeMedal(id, m.medal.key))">Zurücknehmen</ConfirmButton>
      </li>
    </ul>
    <p v-else class="muted">{{ earned ? 'Noch keine.' : 'Wird geladen.' }}</p>
  </section>
</template>

<style scoped>
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(320px, 100%), 1fr)); gap: 8px; margin: 12px 0 0; padding: 0; list-style: none; }
li { display: flex; align-items: center; gap: 10px; padding: 8px; border: 1px solid var(--line); }
li div { flex: 1; min-width: 0; }
</style>
