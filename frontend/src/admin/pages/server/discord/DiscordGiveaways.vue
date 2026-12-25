<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { giftText } from '@/lib/rewards'
import type { Gift } from '@/lib/types'
import { adminApi } from '../../../api'
import { formatStamp, fromLocalInput, toLocalInput } from '../../../dates'
import { useAdmin } from '../../../store'
import type { DiscordGiveaway } from '../../../types'
import ConfirmButton from '../../../components/ConfirmButton.vue'
import GiftFields from '../../boosters/GiftFields.vue'

/** Gewinnspiele: das Team legt Preis und Ende fest, Ziehung und Gutschrift macht der Bot. */
const DAY_MS = 86_400_000
const admin = useAdmin()
const rows = ref<DiscordGiveaway[]>()
const busy = ref(false)
const boosted = ref(false)
const booster = ref<Gift>({ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 })
const fresh = () => ({ title: '', text: '', credits: 50_000, winners: 1, ends: toLocalInput(new Date(Date.now() + DAY_MS).toISOString()) })
const form = reactive(fresh())

async function act(action: () => Promise<DiscordGiveaway[]>, message?: string) {
  busy.value = true
  const next = await admin.attempt(action)
  busy.value = false
  if (next) {
    rows.value = next
    if (message) admin.notify(message)
  }
  return next !== undefined
}
onMounted(() => act(adminApi.discordGiveaways))
async function start() {
  const { ends, ...rest } = form
  const draft = { ...rest, endsAt: fromLocalInput(ends) ?? '', booster: boosted.value ? booster.value : undefined }
  if (await act(() => adminApi.startGiveaway(draft), 'Gewinnspiel gestartet')) Object.assign(form, fresh())
}
const prize = (g: DiscordGiveaway) => [g.credits ? `${formatNumber(g.credits)} Credits` : '', g.booster ? giftText(g.booster) : ''].filter(Boolean).join(' und ')
const result = (g: DiscordGiveaway) => (g.cancelled ? 'Abgesagt' : !g.endedAt ? `Läuft bis ${formatStamp(g.endsAt)}` : g.won.length ? `Gewonnen: ${g.won.join(', ')}` : 'Niemand hat mitgemacht')
</script>

<template>
  <div class="boxes">
    <form class="box" @submit.prevent="start">
      <h2>Neues Gewinnspiel</h2>
      <label class="field">Titel <input v-model="form.title" class="input" maxlength="100" required /></label>
      <label class="field">Text, auf Wunsch <textarea v-model="form.text" class="input" rows="3" maxlength="1500" /></label>
      <label class="field">Credits je Gewinner <input v-model.number="form.credits" class="input" type="number" min="0" max="100000000" required /></label>
      <label class="check"><input v-model="boosted" type="checkbox" /> Dazu ein Booster</label>
      <GiftFields v-if="boosted" v-model="booster" />
      <label class="field">Gewinner <input v-model.number="form.winners" class="input" type="number" min="1" max="50" required /></label>
      <label class="field">Ende <input v-model="form.ends" class="input" type="datetime-local" required /></label>
      <p class="muted">Erscheint im Kanal „gewinnspiele“ mit einem Knopf zum Mitmachen. Mitmachen kann nur, wer sein Spielkonto verknüpft hat, der Gewinn landet dann von selbst im Spiel.</p>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Starten</button></div>
    </form>

    <section class="box">
      <h2>Bisher</h2>
      <p v-if="rows && !rows.length" class="muted">Noch keine Gewinnspiele.</p>
      <ul v-else class="rows">
        <li v-for="g in rows" :key="g.id">
          <strong>{{ g.title }}</strong>
          <span>{{ prize(g) }}, {{ g.winners === 1 ? 'ein Gewinner' : `${g.winners} Gewinner` }}</span>
          <span class="muted">{{ result(g) }}. {{ g.entries === 1 ? 'Eine Person' : `${g.entries} Personen` }} dabei, gestartet von {{ g.createdBy }}</span>
          <ConfirmButton v-if="!g.endedAt" small title="Gewinnspiel absagen" :text="`Bei „${g.title}“ gewinnt dann niemand.`" :disabled="busy" @confirm="act(() => adminApi.cancelGiveaway(g.id), 'Abgesagt')">Absagen</ConfirmButton>
        </li>
      </ul>
    </section>
  </div>
</template>

<style scoped>
.rows { list-style: none; margin: 0; padding: 0; display: grid; gap: 0.9rem; }
.rows li { display: grid; gap: 0.15rem; justify-items: start; min-width: 0; overflow-wrap: anywhere; }
</style>
