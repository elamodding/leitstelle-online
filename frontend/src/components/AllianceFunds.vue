<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import { giftName, isRunning, KIND_EFFECT, KIND_NAME } from '@/lib/rewards'
import type { AllianceProject, BoosterKind, ProjectKind } from '@/lib/types'
import { useFunds } from '@/lists'

/** Verbandsprojekte und Verbandsbooster aus der Kasse. */
const game = useGame()
const funds = useFunds()
onMounted(funds.load)
const busy = ref(false)
const treasury = computed(() => game.alliance?.treasury ?? 0)

const amounts = reactive<Partial<Record<ProjectKind, number>>>({})
const missing = (p: AllianceProject) => Math.max(0, (p.price ?? 0) - p.paid)
const share = (p: AllianceProject) => `${p.price ? Math.min(100, (100 * p.paid) / p.price) : 100}%`
const number = (value: number) => formatNumber(value)
async function pay(p: AllianceProject, amount: number) {
  // Nach einer Preissenkung kann schon genug eingezahlt sein, dann kostet der Abschluss nichts mehr.
  const paid = missing(p) === 0
  if (!paid && !(amount > 0 && confirm(`${number(amount)} Credits aus der Verbundskasse in „${p.label}“ einzahlen? Das Geld kommt nicht zurück.`))) return
  busy.value = true
  if (await funds.change(() => api.payProject(p.kind, p.stage + 1, paid ? 1 : amount))) {
    amounts[p.kind] = undefined
    game.toast(amount >= missing(p) ? `${p.label}: Stufe ${p.stage + 1} ist fertig` : 'Eingezahlt', 'success')
  }
  busy.value = false
}

const kind = ref<BoosterKind>('WORK')
const hours = ref(1)
const offer = computed(() => funds.data?.boosters)
const price = computed(() => hours.value * (offer.value?.pricePerHour ?? 0))
const active = computed(() => game.world.rewards.active.filter((b) => b.scope === 'ALLIANCE' && Date.parse(b.endsAt!) > game.now))
async function buy() {
  if (!confirm(`Verbandsbooster „${KIND_NAME[kind.value]}“ für ${number(price.value)} Credits aus der Verbundskasse starten?`)) return
  busy.value = true
  if (await funds.change(() => api.buyAllianceBooster(kind.value, hours.value, price.value))) game.toast('Der Booster gilt für alle Mitglieder', 'success')
  else void funds.load()
  busy.value = false
}
</script>

<template>
  <div v-if="funds.data && game.alliance" class="pane">
    <p>In der Kasse: <strong>{{ number(treasury) }} Credits</strong></p>

    <h3>Verbandsprojekte</h3>
    <p class="muted">Jede fertige Stufe macht alle Mitglieder dauerhaft schneller, auch zusammen mit Boostern. Eingezahlt wird aus der Kasse, auch in kleinen Beträgen. Wer den Verbund verlässt, hat den Vorteil nicht mehr.</p>
    <div class="projects">
      <article v-for="p in funds.data.projects" :key="p.kind">
        <header><h4>{{ p.label }}</h4><b>{{ p.percent ? `+${number(p.percent)} %` : 'noch nichts' }}</b></header>
        <p>Macht {{ p.effect }} schneller.</p>
        <template v-if="p.price !== undefined">
          <p class="muted">Stufe {{ p.stage + 1 }}: {{ number(p.paid) }} von {{ number(p.price) }} Credits</p>
          <div class="meter" role="progressbar" :aria-label="`Stufe ${p.stage + 1} von ${p.label}`" :aria-valuenow="p.paid" aria-valuemin="0" :aria-valuemax="p.price"><i :style="{ width: share(p) }" /></div>
          <button v-if="game.can('FINANCE') && !missing(p)" class="btn btn-small btn-primary" :disabled="busy" @click="pay(p, 0)">Stufe abschließen</button>
          <form v-else-if="game.can('FINANCE')" class="row" @submit.prevent="pay(p, Math.min(amounts[p.kind] ?? 0, missing(p)))">
            <input v-model.number="amounts[p.kind]" class="input" type="number" min="1" :max="missing(p)" placeholder="Betrag" :aria-label="`Betrag für ${p.label}`" />
            <button class="btn btn-small btn-primary" :disabled="busy || !amounts[p.kind] || amounts[p.kind]! > treasury">Einzahlen</button>
            <button type="button" class="btn btn-small" :disabled="busy || treasury < missing(p)" @click="pay(p, missing(p))">Stufe fertig bezahlen</button>
          </form>
        </template>
        <p v-else class="muted">Alle Stufen sind fertig.</p>
      </article>
    </div>
    <p v-if="!game.can('FINANCE')" class="muted">Einzahlen darf, wer im Verbund die Kasse verwaltet. Du hilfst mit einer Spende auf der Seite „Kasse“.</p>

    <h3>Verbandsbooster</h3>
    <p class="muted">Ein Booster aus der Kasse gilt sofort für alle Mitglieder. Läuft schon ein gleicher, beginnt er danach. Credits-Booster gibt es hier nicht.</p>
    <ul v-if="active.length" class="active">
      <li v-for="b in active" :key="b.id"><b>{{ giftName(b) }}</b> <span class="muted">{{ isRunning(b, game.now) ? `läuft bis ${formatDateTime(b.endsAt!)}` : `beginnt ${formatDateTime(b.startsAt!)}` }}</span></li>
    </ul>
    <p v-if="!offer?.available" class="muted">Booster sind zurzeit abgeschaltet.</p>
    <form v-else-if="game.can('FINANCE')" class="card" @submit.prevent="buy">
      <div class="row">
        <label class="field">Booster <select v-model="kind" class="input"><option v-for="k in offer.kinds" :key="k" :value="k">{{ KIND_NAME[k] }}</option></select></label>
        <label class="field">Dauer <select v-model="hours" class="input"><option v-for="n in offer.maxHours" :key="n" :value="n">{{ n }} {{ n === 1 ? 'Stunde' : 'Stunden' }}</option></select></label>
        <button class="btn btn-primary" :disabled="busy || price > treasury">Für {{ number(price) }} Credits starten</button>
      </div>
      <p class="muted">{{ KIND_EFFECT[kind] }}</p>
      <p v-if="price > treasury" class="muted" role="status">In der Verbundskasse ist nicht genug Geld.</p>
    </form>
    <p v-else class="muted">Verbandsbooster startet, wer im Verbund die Kasse verwaltet.</p>
  </div>
</template>

<style scoped>
.projects { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 340px), 1fr)); gap: 12px; }
article { display: grid; gap: 8px; align-content: start; padding: 14px; background: var(--surface-2); }
article header { display: flex; align-items: baseline; justify-content: space-between; gap: 10px; }
h4, article p { margin: 0; }
h4 { font: 600 20px/1.1 var(--font-head); }
.meter { height: 10px; background: var(--track); }
.meter i { display: block; height: 100%; background: var(--own, var(--brand-red)); transition: width 0.4s; }
.row { display: flex; flex-wrap: wrap; align-items: end; gap: 8px; }
article .input { width: 130px; }
.active { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
.active li { padding: 8px 12px; background: var(--surface-2); }
</style>
