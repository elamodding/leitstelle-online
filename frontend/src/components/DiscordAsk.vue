<script setup lang="ts">
import { computed } from 'vue'
import { RESTORE_HINT, linkedText, useDiscordLink } from '@/discordLink'
import { useGame } from '@/game'
import { formatClock, formatNumber } from '@/lib/format'
import BaseDialog from './BaseDialog.vue'
import WeeklyCode from './WeeklyCode.vue'

/** Erinnert ab und zu daran, das Spielkonto mit Discord zu verknüpfen. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const { account, code, busy, copied, copy, request, login } = useDiscordLink((now, before) => {
  if (!now.name) return
  game.toast(linkedText(now, before), 'success')
  emit('close')
})
const weekly = computed(() => game.world.discord?.code)
const GAINS = ['Deine Rolle passt sich deinem Rang an', 'Gewinnspiele, Quiz und Neuigkeiten zuerst', 'Tickets auch auf Discord beantworten']
</script>

<template>
  <BaseDialog title="Komm zu uns auf Discord" @close="emit('close')">
    <div class="ask">
      <svg class="scene" viewBox="0 0 640 250" role="img" aria-label="Löschfahrzeug mit Blaulicht bei Nacht, darüber Nachrichten der Mannschaft">
        <defs>
          <linearGradient id="da-sky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#17080a" /><stop offset="1" stop-color="#8f1218" /></linearGradient>
          <radialGradient id="da-beam"><stop offset="0" stop-color="#9fd0ff" stop-opacity="0.95" /><stop offset="1" stop-color="#9fd0ff" stop-opacity="0" /></radialGradient>
        </defs>
        <rect width="640" height="250" fill="url(#da-sky)" />
        <path fill="#0f0607" d="M0 206v-62h34v-26h40v44h22v-70h46v26h20v58h30v-38h52v36h26v-84h16l8-16 8 16h16v72h34v-40h44v48h26v-68h50v26h22v44h36v-30h42v50h28v-40h40v54z" />
        <g fill="#f2c80f" opacity="0.75"><path d="M44 128h8v8h-8zM58 128h8v8h-8zM106 102h8v8h-8zM122 118h8v8h-8zM204 140h8v8h-8zM222 140h8v8h-8zM352 150h8v8h-8zM470 116h8v8h-8zM486 132h8v8h-8zM590 162h8v8h-8z" /></g>
        <rect y="206" width="640" height="44" fill="#161617" /><path stroke="#e9e7e2" stroke-width="3" stroke-dasharray="34 24" d="M0 232h640" />
        <circle class="beam" cx="214" cy="116" r="78" fill="url(#da-beam)" /><circle class="beam late" cx="388" cy="116" r="78" fill="url(#da-beam)" />
        <g>
          <path fill="#e3121b" d="M176 126h172v86H176zM352 126h54l34 42v44h-88z" /><path fill="#fff" d="M176 176h172v9H176zM352 176h88v9h-88z" />
          <path fill="#1d2733" d="M362 136h40l25 32h-65z" /><path fill="#b80e16" d="M188 138h44v32h-44zM240 138h44v32h-44zM292 138h44v32h-44z" />
          <path fill="none" stroke="#c9c7c2" stroke-width="4" d="M184 118h156M184 110h156M200 110v8M226 110v8M252 110v8M278 110v8M304 110v8M330 110v8" />
          <path class="lamp" fill="#4aa3ff" d="M202 112h24v13h-24z" /><path class="lamp late" fill="#4aa3ff" d="M376 112h24v14h-24z" />
          <g fill="#0b0b0b" stroke="#a3a09a" stroke-width="5"><circle cx="218" cy="212" r="19" /><circle cx="306" cy="212" r="19" /><circle cx="398" cy="212" r="19" /></g>
          <path fill="#ffe9a8" d="M430 190h12v10h-12z" />
        </g>
        <g class="bubble"><path fill="#f3f1ec" d="M28 22h168v54H72l-18 17V76H28z" /><circle cx="52" cy="49" r="13" fill="#e3121b" /><path stroke="#55524d" stroke-width="7" stroke-linecap="round" d="M78 42h94M78 57h62" /></g>
        <g class="bubble two"><path fill="#f3f1ec" d="M446 14h170v54h-28v17l-18-17H446z" /><circle cx="470" cy="41" r="13" fill="#2b8a3e" /><path stroke="#55524d" stroke-width="7" stroke-linecap="round" d="M496 34h92M496 49h70" /></g>
        <g class="bubble three"><path fill="#f3f1ec" d="M482 100h130v44H520l-16 14v-14h-22z" /><circle cx="504" cy="122" r="11" fill="#f07a13" /><path stroke="#55524d" stroke-width="7" stroke-linecap="round" d="M526 122h64" /></g>
      </svg>
      <div class="text">
        <div class="gifts">
          <p v-if="account?.reward" class="gift"><b>{{ formatNumber(account.reward) }}</b> Credits einmalig, sobald du dein Konto verknüpfst</p>
          <p v-if="weekly" class="gift"><b>{{ formatNumber(weekly.credits) }}</b> Credits jede Woche mit einem <strong>exklusiven Code</strong>, den es nur auf unserem Discord gibt</p>
        </div>
        <ul><li v-for="g in GAINS" :key="g">{{ g }}</li></ul>
        <p v-if="code" role="status">Drücke auf Discord im Kanal „konto-verknüpfen“ auf „Code eingeben“ oder schreibe <code>/verknuepfen</code>, dazu diesen Code. Er gilt bis {{ formatClock(code.expiresAt) }} Uhr: <strong class="code">{{ code.code }}</strong></p>
        <div class="buttons">
          <button v-if="code" class="btn" @click="copy">{{ copied ? 'Kopiert' : 'Code kopieren' }}</button>
          <button v-if="account?.login" class="btn btn-primary" :disabled="busy" @click="login">Jetzt verknüpfen</button>
          <button v-else class="btn btn-primary" :disabled="busy || !account" @click="request">{{ code ? 'Neuer Code' : 'Code zum Verknüpfen holen' }}</button>
          <a v-if="account?.invite" class="btn" :href="account.invite" target="_blank" rel="noopener noreferrer">Server beitreten</a>
          <button class="btn btn-quiet" @click="emit('close')">Später</button>
        </div>
        <p class="muted">Du musst zuerst auf unserem Server sein. Verknüpfen geht auch jederzeit in den Einstellungen. <template v-if="account?.login && account.restore === 'ASK'">{{ RESTORE_HINT }}</template></p>
        <WeeklyCode v-if="weekly && !weekly.redeemed" asking class="weekly" />
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
.ask { display: grid; }
.scene { display: block; width: 100%; height: auto; }
.lamp { animation: blink 0.9s steps(1) infinite; }
.beam { animation: glow 0.9s steps(1) infinite; }
.late { animation-delay: 0.45s; }
@keyframes blink { 50% { fill: #16304d; } }
@keyframes glow { 50% { opacity: 0; } }
.bubble { animation: pop 0.45s 0.25s var(--ease) both; transform-box: fill-box; transform-origin: 20% 100%; }
.two { animation-delay: 0.6s; }
.three { animation-delay: 0.95s; }
@keyframes pop { from { opacity: 0; transform: scale(0.6); } }
.text { display: grid; gap: 12px; padding: 16px 18px 18px; }
p { margin: 0; }
.gifts { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 10px; }
.gift { padding: 12px 14px; background: var(--surface-2); border-left: 3px solid var(--brand-red); font-size: 15px; line-height: 1.35; }
.weekly { padding-top: 12px; border-top: 1px solid var(--line); }
.gift b { display: block; margin-bottom: 4px; color: #fff; font: 700 34px/1 var(--font-head); font-variant-numeric: tabular-nums; }
ul { display: grid; gap: 4px; margin: 0; padding-left: 18px; }
li::marker { color: var(--brand-red); }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
a.btn { color: inherit; text-decoration: none; }
.code { font: 700 1.4rem ui-monospace, monospace; letter-spacing: 0.15em; user-select: all; }
@media (prefers-reduced-motion: reduce) { .lamp, .beam, .bubble { animation: none; } }
</style>
