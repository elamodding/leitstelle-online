<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { giftName, giftText, isRunning, minutesText, scopeName } from '@/lib/rewards'
import type { Booster, Gift, SpecialReward } from '@/lib/types'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import PageTitle from '../components/PageTitle.vue'
import TabBar from '../components/TabBar.vue'
import TargetSearch from '../components/TargetSearch.vue'
import RightBox from '../components/RightBox.vue'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import type { BoosterOverview, Named } from '../types'
import GiftFields from './boosters/GiftFields.vue'
import SpecialForm from './boosters/SpecialForm.vue'

const admin = useAdmin()
const data = ref<BoosterOverview>()
const busy = ref(false)
const audience = ref<'player' | 'alliance' | 'all'>('player')
const player = ref<Named>()
const alliance = ref<Named>()
const form = reactive({ count: 1, reason: '' })
const gift = ref<Gift>({ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 })
/** Bestand des gesuchten Spielers. */
const looked = ref<Named>()
const stock = ref<Booster[]>()

async function load() {
  const result = await admin.attempt(adminApi.boosters)
  if (result) data.value = result
}
onMounted(load)
async function loadStock() {
  const wanted = looked.value?.id
  stock.value = undefined
  if (wanted === undefined) return
  const result = await admin.attempt(() => adminApi.playerBoosters(wanted))
  if (result && looked.value?.id === wanted) stock.value = result
}
watch(looked, loadStock)

const { tabs, tab, rest, open } = useTab('booster')
// Alte Lesezeichen auf eine besondere Belohnung stehen noch ohne Reiter da.
if (/^(neu|\d+)$/.test(admin.id ?? '')) admin.go('booster', `besondere/${admin.id}`)
/** `besondere/neu` öffnet ein leeres Formular, sonst die Nummer der Belohnung. */
const edited = computed(() => data.value?.specials.find((s) => String(s.reward.id) === rest.value)?.reward)
const counts = computed(() => data.value && { laufend: data.value.active.length, besondere: data.value.specials.length })
const target = computed(() => (audience.value === 'player' ? player.value?.name : audience.value === 'alliance' ? alliance.value && `alle Mitglieder von ${alliance.value.name}` : 'alle Spieler'))
const valid = computed(() => !!target.value && form.reason.trim() !== '' && form.count >= 1 && form.count <= 20
  && gift.value.factor >= 1.1 && gift.value.factor <= 10 && gift.value.minutes >= 1 && gift.value.minutes <= 10_080)

async function grant() {
  if (!valid.value || busy.value) return
  busy.value = true
  const result = await admin.attempt(() => adminApi.grantBoosters({
    userId: audience.value === 'player' ? player.value?.id : undefined,
    allianceId: audience.value === 'alliance' ? alliance.value?.id : undefined,
    booster: gift.value, count: form.count, reason: form.reason.trim(),
  }))
  busy.value = false
  if (!result) return
  admin.notify(`Booster an ${formatNumber(result.players)} Spieler vergeben`)
  form.reason = ''
  await Promise.all([load(), loadStock()])
}
async function withdraw(booster: Booster) {
  if (await admin.run(booster.startsAt ? 'Booster beendet' : 'Booster zurückgenommen', () => adminApi.withdrawBooster(booster.id))) await Promise.all([load(), loadStock()])
}
async function remove(id: number) {
  if (await admin.run('Belohnung gelöscht', () => adminApi.deleteSpecial(id))) await load()
}
async function saved() {
  await load()
  admin.go('booster', 'besondere')
}
const state = (reward: SpecialReward) => (new Date(reward.startAt).getTime() > Date.now() ? { text: 'geplant', style: '' }
  : new Date(reward.endAt).getTime() > Date.now() ? { text: 'abholbar', style: 'tag-good' } : { text: 'beendet', style: '' })
const phase = (b: Booster) => (!b.startsAt ? 'im Bestand' : isRunning(b, Date.now()) ? `läuft bis ${formatStamp(b.endsAt!)}` : `beginnt ${formatStamp(b.startsAt)}`)
</script>

<template>
  <SpecialForm v-if="data && tab === 'besondere' && (rest === 'neu' || edited)" :key="rest" :reward="edited" @saved="saved" />
  <section v-else class="page">
    <div class="page-head"><PageTitle /></div>
    <p v-if="data && !data.enabled" class="muted">Booster sind zurzeit abgeschaltet. Einschalten kannst du sie unter „System“ bei den Funktionen. Dort steht auch der Schalter für die täglichen Belohnungen, ihre Beträge unter „Wirtschaft“.</p>

    <TabBar :tabs="tabs" :tab="tab" :counts="counts" soft @open="open($event as typeof tab)" />

    <form v-if="tab === 'vergeben'" class="box" @submit.prevent>
      <RightBox right="BOOSTERS_GIVE">
      <h2>Booster vergeben</h2>
      <div class="fields">
        <label class="field">Empfänger
          <select v-model="audience" class="input">
            <option value="player">Ein Spieler</option>
            <option value="alliance">Alle Mitglieder eines Verbunds</option>
            <option value="all">Alle Spieler</option>
          </select>
        </label>
        <TargetSearch v-if="audience === 'player'" key="p" v-model="player" kind="players" label="Spieler" />
        <TargetSearch v-else-if="audience === 'alliance'" key="a" v-model="alliance" kind="alliances" label="Verbund" />
        <label class="field">Stück je Empfänger <input v-model.number="form.count" class="input" type="number" min="1" max="20" required /></label>
        <label class="field">Anlass, sehen die Spieler <input v-model="form.reason" class="input" maxlength="100" placeholder="z. B. Danke fürs Testen" required /></label>
      </div>
      <GiftFields v-model="gift" />
      <p class="muted">Der Booster landet im Bestand. Wann er startet, entscheidet der Spieler. Einen Verbandsbooster kann nur einsetzen, wer einem Verbund angehört.</p>
      <div class="actions">
        <ConfirmButton title="Booster vergeben" :disabled="!valid || busy" :text="`${form.count} × ${giftText(gift)} an ${target}?`" @confirm="grant">Vergeben</ConfirmButton>
      </div>
      </RightBox>
    </form>

    <section v-else-if="tab === 'laufend'" class="box">
      <h2>Laufende und eingereihte Booster</h2>
      <p v-if="data" class="muted">{{ formatNumber(data.stock) }} weitere liegen ungenutzt bei den Spielern.</p>
      <div v-if="data?.active.length" class="scroll"><table class="table">
        <thead><tr><th>Booster</th><th>Spieler</th><th>Woher</th><th>Stand</th><th></th></tr></thead>
        <tbody>
          <tr v-for="b in data.active" :key="b.id">
            <td>{{ giftName(b) }} <span class="muted">{{ scopeName(b) }}</span></td><td>{{ b.owner }}</td><td>{{ b.source }}</td><td>{{ phase(b) }}</td>
            <td><ConfirmButton v-if="admin.can('BOOSTERS_GIVE')" small title="Beenden" :text="`${giftName(b)} von ${b.owner} sofort beenden?`" @confirm="withdraw(b)">Beenden</ConfirmButton></td>
          </tr>
        </tbody>
      </table></div>
      <EmptyNote v-else-if="data" icon="bolt" title="Gerade läuft kein Booster" />
    </section>

    <section v-else-if="tab === 'spieler'" class="box">
      <h2>Booster eines Spielers</h2>
      <div class="fields"><TargetSearch v-model="looked" kind="players" label="Spieler" /></div>
      <div v-if="stock?.length" class="scroll"><table class="table">
        <thead><tr><th>Booster</th><th>Dauer</th><th>Woher</th><th>Erhalten</th><th>Stand</th><th></th></tr></thead>
        <tbody>
          <tr v-for="b in stock" :key="b.id">
            <td>{{ giftName(b) }} <span class="muted">{{ scopeName(b) }}</span></td><td>{{ minutesText(b.minutes) }}</td><td>{{ b.source }}</td><td>{{ formatStamp(b.createdAt) }}</td><td>{{ phase(b) }}</td>
            <td><ConfirmButton v-if="admin.can('BOOSTERS_GIVE')" small :title="b.startsAt ? 'Beenden' : 'Zurücknehmen'" :text="`${giftName(b)} von ${b.owner} ${b.startsAt ? 'sofort beenden' : 'zurücknehmen'}?`" @confirm="withdraw(b)">{{ b.startsAt ? 'Beenden' : 'Zurücknehmen' }}</ConfirmButton></td>
          </tr>
        </tbody>
      </table></div>
      <EmptyNote v-else-if="stock" icon="bolt" title="Dieser Spieler hat keinen Booster" />
    </section>

    <section v-else class="box">
      <div class="page-head">
        <h2>Besondere Belohnungen</h2>
        <button v-if="admin.can('BOOSTERS_EDIT')" class="btn btn-primary" @click="admin.go('booster', 'besondere/neu')">Neue Belohnung</button>
      </div>
      <p class="muted">Jeder Spieler kann sie im angegebenen Zeitraum einmal abholen, zum Beispiel in der Silvesternacht.</p>
      <article v-for="{ reward, claims } in data?.specials" :key="reward.id">
        <div class="page-head">
          <h3>{{ reward.title }}</h3>
          <span class="tag" :class="state(reward).style">{{ state(reward).text }}</span>
          <button class="btn btn-small" :aria-label="`${reward.title} ${admin.can('BOOSTERS_EDIT') ? 'bearbeiten' : 'ansehen'}`" @click="admin.go('booster', `besondere/${reward.id}`)">{{ admin.can('BOOSTERS_EDIT') ? 'Bearbeiten' : 'Ansehen' }}</button>
          <ConfirmButton v-if="admin.can('BOOSTERS_EDIT')" small title="Löschen" :text="`„${reward.title}“ löschen? Wer sie noch nicht abgeholt hat, bekommt nichts mehr.`" @confirm="remove(reward.id)">Löschen</ConfirmButton>
        </div>
        <p class="muted">{{ formatStamp(reward.startAt) }} bis {{ formatStamp(reward.endAt) }}, {{ formatNumber(claims) }}-mal abgeholt</p>
        <p>{{ [reward.credits ? `${formatNumber(reward.credits)} Credits` : '', ...reward.boosters.map(giftText)].filter(Boolean).join(' · ') }}</p>
      </article>
      <EmptyNote v-if="data && !data.specials.length" icon="gift" title="Noch keine Belohnung geplant" />
    </section>
  </section>
</template>

<style scoped>
.page-head h2, .page-head h3 { margin-right: auto; }
article { padding: 10px 0; border-top: 1px solid var(--line); }
</style>
