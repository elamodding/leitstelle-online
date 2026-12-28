<script setup lang="ts">
import { ref } from 'vue'
import FormattedText from '@/components/FormattedText.vue'
import { request } from '@/lib/api'
import { formatDate, formatNumber } from '@/lib/format'
import { useLoad } from '@/site/load'
import PageProblem from '@/site/PageProblem.vue'
import SiteShell from '@/site/SiteShell.vue'
import { host, share } from './goal'
import PayPalBox from './PayPalBox.vue'
import PayPalReturn from './PayPalReturn.vue'
import type { Info, Way } from './types'

const start = ['/', '/donation.html'].includes(location.pathname)
const { data: info, problem, reload } = useLoad(() => 0, () => request<Info>('GET', '/api/v1/donation'))
const query = new URLSearchParams(location.search)
const returned = ['fertig', 'abbruch'].includes(query.get('paypal') ?? '')
const order = query.get('paypal') === 'fertig' ? query.get('token') ?? '' : null
const copied = ref<number>()
const refused = ref<number>()
async function copy(way: Way, index: number) {
  const done = await navigator.clipboard?.writeText(way.text).then(() => true, () => false) ?? false
  copied.value = done ? index : undefined
  refused.value = done ? undefined : index
}
</script>

<template>
  <SiteShell name="Spenden" :game="info?.game" :imprint="info?.page?.imprint" :privacy="info?.page?.privacy">
    <template v-if="info?.forum" #actions><a class="btn btn-quiet" :href="info.forum">Forum</a></template>
    <PageProblem v-if="!start" :problem="{ status: 404, text: 'Diese Seite gibt es nicht.' }" />
    <PayPalReturn v-if="start && returned" class="returned" :order="order" />
    <PageProblem v-if="start && problem" :problem="problem.status ? problem : { status: 0, text: 'Der Server ist gerade nicht erreichbar.' }" @retry="reload" />
    <PageProblem v-else-if="start && info && !info.page" :problem="{ status: 403, text: 'Die Spendenseite ist zurzeit geschlossen.' }" />
    <div v-else-if="start && info?.page" class="page">
      <h1>Leitstelle-Live unterstützen</h1>
      <FormattedText class="lead" :text="info.page.text" />

      <section v-if="info.page.goal" class="goal">
        <h2>{{ info.page.goal.title }}</h2>
        <div class="track" role="progressbar" :aria-valuenow="share(info.page.goal)" aria-valuemin="0" aria-valuemax="100" :aria-label="info.page.goal.title"><i :style="{ width: `${share(info.page.goal)}%` }" /></div>
        <p><b>{{ formatNumber(info.page.goal.received) }} €</b> von {{ formatNumber(info.page.goal.target) }} €<span v-if="info.page.goal.asOf" class="muted">, Stand {{ formatDate(info.page.goal.asOf) }}</span></p>
      </section>

      <section>
        <h2>So kannst du spenden</h2>
        <PayPalBox v-if="info.paypal" :offer="info.paypal" />
        <h3 v-if="info.paypal && info.page.ways.length" class="more">Andere Wege</h3>
        <ul v-if="info.page.ways.length" class="ways">
          <li v-for="(way, i) in info.page.ways" :key="i" class="sheet">
            <h3>{{ way.title }}</h3>
            <p v-if="way.text" class="details">{{ way.text }}</p>
            <div class="actions">
              <a v-if="way.url" class="btn btn-primary" :href="way.url" target="_blank" rel="noopener noreferrer nofollow">Weiter zu {{ host(way.url) }}</a>
              <button v-if="way.text" type="button" class="btn" @click="copy(way, i)">{{ copied === i ? 'Kopiert' : 'Angaben kopieren' }}</button>
            </div>
            <p v-if="refused === i" class="muted" role="status">Dein Browser lässt das Kopieren nicht zu. Markiere die Angaben oben und kopiere sie von Hand.</p>
          </li>
        </ul>
      </section>

      <section class="facts">
        <h2>Gut zu wissen</h2>
        <ul>
          <li><b>Keine Gegenleistung.</b> Für eine Spende bekommst du im Spiel nichts: keine Credits, keine Fahrzeuge, keinen Rang. Alle spielen unter denselben Bedingungen.</li>
          <li><b>Freiwillig.</b> Das Spiel bleibt kostenlos, ob du spendest oder nicht. Gib nur, was du gut entbehren kannst. Bist du minderjährig, frag vorher deine Eltern.</li>
          <li><b>Bezahlt wird beim Anbieter.</b> Diese Seite fragt keine Zahlungsdaten ab. Das Spiel speichert nicht, wer gespendet hat, und verbindet Spenden nicht mit Spielerkonten.</li>
          <li v-if="info.page.receipts"><b>Spendenquittung.</b> Der Empfänger stellt dir auf Wunsch eine Zuwendungsbestätigung aus.</li>
          <li v-else><b>Keine Spendenquittung.</b> Der Empfänger ist nicht als gemeinnützig anerkannt. Von der Steuer absetzen kannst du die Spende deshalb nicht.</li>
        </ul>
        <h3>Wer das Geld bekommt</h3>
        <p class="operator">{{ info.page.operator }}</p>
      </section>
    </div>
  </SiteShell>
</template>

<style scoped>
.page { max-width: 760px; margin: 0 auto; }
.page > * + * { margin-top: 32px; }
h1 { font-size: 36px; }
h2 { margin-bottom: 12px; font-size: 24px; }
h3 { font-size: 19px; }
.returned { max-width: 760px; margin: 0 auto 24px; }
.more { margin: 20px 0 10px; }
.lead { margin-top: 12px; font-size: 17px; line-height: 1.6; }
.track { height: 14px; overflow: hidden; background: var(--track); border-radius: var(--radius); }
.track i { display: block; height: 100%; background: var(--brand-red); }
.goal p { margin-top: 8px; }
.ways { display: grid; gap: 10px; margin: 0; padding: 0; list-style: none; }
.ways li { display: grid; gap: 10px; padding: 16px; }
.details, .operator { white-space: pre-line; overflow-wrap: anywhere; }
.facts ul { display: grid; gap: 10px; margin: 0 0 20px; padding-left: 18px; line-height: 1.5; }
</style>
