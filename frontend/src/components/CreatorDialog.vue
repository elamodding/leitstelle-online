<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { inviteLink, peopleText, progress, rewardParts, rewardText } from '@/creator'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDate, formatNumber } from '@/lib/format'
import type { CreatorCode } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const codes = ref<CreatorCode[]>()
const copied = ref('')

async function load() {
  codes.value = await game.attempt(api.creatorCodes) ?? codes.value
}
onMounted(load)
// Meldet sich jemand mit dem Code an, erneuert der Server die Belohnungen. Dann stimmt auch die Zahl hier nicht mehr.
watch(() => game.world.rewards, load)

const link = (code: string) => inviteLink(code, location.origin)
async function copy(text: string) {
  const done = await navigator.clipboard?.writeText(text).then(() => true, () => false) ?? false
  if (done) copied.value = text
  else game.toast('Kopieren geht hier nicht. Markiere den Text und kopiere ihn selbst.', 'error')
}
const canShare = 'share' in navigator
const share = (code: string) => navigator.share({ title: 'Leitstelle-Live', text: `Spiel mit mir Leitstelle-Live. Mit meinem Code ${code} bekommst du eine Belohnung zum Start.`, url: link(code) }).catch(() => undefined)
</script>

<template>
  <BaseDialog title="Dein Creator-Code" wide @close="emit('close')">
    <p v-if="codes && (viewedPlayer || !codes.length)" class="empty">Hier gibt es gerade keinen Creator-Code.</p>
    <article v-for="c in codes" v-else :key="c.code">
      <div class="top">
        <section class="sign">
          <h3>{{ c.code }}</h3>
          <p v-if="!c.active" class="off">Gerade abgeschaltet, neue Spieler können ihn nicht eingeben.</p>
          <p class="link">{{ link(c.code) }}</p>
          <div class="buttons">
            <button class="btn btn-primary" @click="copy(link(c.code))">{{ copied === link(c.code) ? 'Link kopiert' : 'Link kopieren' }}</button>
            <button class="btn" @click="copy(c.code)">{{ copied === c.code ? 'Code kopiert' : 'Code kopieren' }}</button>
            <button v-if="canShare" class="btn" @click="share(c.code)">Teilen</button>
          </div>
          <p class="muted">Wer deinen Link öffnet, hat den Code bei der Registrierung schon ausgefüllt. Neue Spieler bekommen: {{ rewardText(c.welcome) }}</p>
        </section>
        <section class="count">
          <strong>{{ formatNumber(c.registrations) }}</strong>
          <span>{{ c.registrations === 1 ? 'Registrierung' : 'Registrierungen' }}</span>
          <template v-if="progress(c)">
            <span class="bar" role="progressbar" :aria-valuenow="Math.round(progress(c)!.share * 100)" aria-valuemin="0" aria-valuemax="100" aria-label="Weg zur nächsten Stufe"><i :style="{ width: `${progress(c)!.share * 100}%` }" /></span>
            <span>Noch <b>{{ formatNumber(progress(c)!.missing) }}</b> bis zur nächsten Belohnung</span>
          </template>
          <span v-else>Du hast alle Stufen erreicht.</span>
        </section>
      </div>
      <h4>Deine Belohnungen</h4>
      <ol>
        <li v-for="s in c.steps" :key="s.count" :class="{ done: s.reachedAt, next: progress(c)?.next.count === s.count }">
          <span class="goal" role="img" :aria-label="peopleText(s.count)"><b>{{ formatNumber(s.count) }}</b></span>
          <span class="gifts"><span v-for="(part, i) in rewardParts(s.reward)" :key="i">{{ part }}</span></span>
          <span class="state">{{ s.reachedAt ? `Erhalten am ${formatDate(s.reachedAt)}` : progress(c)?.next.count === s.count ? 'Als Nächstes' : `ab ${peopleText(s.count)}` }}</span>
        </li>
      </ol>
      <p class="muted">Belohnungen kommen von selbst, sobald du eine Stufe erreichst. Booster findest du danach unter „Belohnungen“ → „Booster“.</p>
    </article>
  </BaseDialog>
</template>

<style scoped>
article { padding: 16px; }
article + article { border-top: 4px solid var(--track); }
p { margin: 0; }
.top { display: grid; grid-template-columns: minmax(0, 1fr) 240px; gap: 4px; }
.sign, .count { display: grid; align-content: start; gap: 10px; padding: 16px; background: var(--surface-2); }
h3 { font-size: 34px; line-height: 1; overflow-wrap: anywhere; }
.off { color: #ffb86b; }
.link { padding: 8px 10px; background: var(--track); font-size: 14px; overflow-wrap: anywhere; user-select: all; }
.buttons { display: flex; flex-wrap: wrap; gap: 6px; }
.count { gap: 6px; background: var(--brand-red); color: #fff; }
.count strong { font: 700 56px/1 var(--font-head); font-variant-numeric: tabular-nums; }
.bar { height: 6px; margin-top: 8px; background: rgb(0 0 0 / 35%); }
.bar i { display: block; height: 100%; background: #fff; transition: width var(--calm) var(--ease); }
h4 { margin: 18px 0 8px; font: 600 18px/1.2 var(--font-head); }
ol { display: grid; gap: 3px; margin: 0 0 12px; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: 76px minmax(0, 1fr) 190px; align-items: center; gap: 14px; min-height: 48px; background: var(--surface-2); }
.goal { display: grid; place-items: center; align-self: stretch; background: var(--track); }
.goal b { font: 700 22px/1 var(--font-head); font-variant-numeric: tabular-nums; }
.gifts { display: flex; flex-wrap: wrap; gap: 2px 14px; padding: 8px 0; font-size: 14px; }
.state { padding-right: 14px; color: var(--text-muted); font-size: 13px; text-align: right; }
.next .goal { background: var(--brand-red); color: #fff; }
.next .state { color: #fff; font-weight: 600; }
.done .goal { background: #2b8a3e; color: #fff; }
.done .gifts { color: var(--text-muted); }
@media (max-width: 720px) {
  .top { grid-template-columns: minmax(0, 1fr); }
  li { grid-template-columns: 60px minmax(0, 1fr); gap: 0 12px; }
  .goal { grid-row: span 2; }
  .gifts { padding: 8px 10px 0 0; }
  .state { padding: 2px 10px 8px 0; text-align: left; }
}
</style>
