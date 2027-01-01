<script setup lang="ts">
import logo from '@branding/logo.png'
import { computed, ref } from 'vue'
import { RESTORE_HINT, linkedText, useDiscordLink } from '@/discordLink'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock, formatNumber } from '@/lib/format'
import type { Profile } from '@/lib/types'
import GuidePicture from './GuidePicture.vue'
import LegalLinks from './LegalLinks.vue'

/** Vor dem Spiel: Das Konto muss mit Discord verknüpft sein. Danach öffnet sich das Spiel von selbst. */
const game = useGame()
const profile = ref<Profile>()
void api.me().then((me) => (profile.value = me)).catch(() => undefined)
const { account, code, busy, request, login } = useDiscordLink((now, before) => {
  if (now.name) game.toast(linkedText(now, before), 'success')
  if (now.name || !now.required) void game.start()
}, true)

const joined = ref(false)
/** Wer lieber einen Code eingibt oder keinen Knopf angeboten bekommt. */
const typing = ref(false)
const quick = computed(() => !!account.value?.login && !typing.value)
/** Der Knopf, der als Nächstes dran ist, leuchtet. */
const step = computed(() => (code.value && !quick.value ? 3 : joined.value || code.value ? 2 : 1))
const staff = computed(() => !!profile.value && profile.value.role !== 'PLAYER')
const copied = ref(false)

async function copy() {
  if (!code.value) return
  copied.value = await navigator.clipboard?.writeText(code.value.code).then(() => true, () => false) ?? false
}
async function renew() {
  copied.value = false
  await request()
}
</script>

<template>
  <main class="gate">
    <img class="logo" :src="logo" alt="Leitstelle-Live" />
    <h1>Verknüpfe dein Discord-Konto</h1>
    <p class="lead">Hallo{{ profile ? ` ${profile.name}` : '' }}! Zum Spielen brauchst du ein kostenloses Discord-Konto auf unserem Server. Dort findest du Mitspieler, Neuigkeiten und Hilfe. Das machst du nur einmal, es dauert etwa zwei Minuten.</p>
    <p v-if="account?.reward" class="gift">Als Dankeschön bekommst du einmalig {{ formatNumber(account.reward) }} Credits.</p>
    <ol :class="{ two: quick }">
      <li :class="{ now: step === 1, done: step > 1 }">
        <GuidePicture name="discordJoin" />
        <h2><b>1</b> Server beitreten</h2>
        <p>Drücke auf den Knopf. Discord öffnet sich, dort nimmst du die Einladung an. Hast du noch kein Konto, kannst du es dabei gleich anlegen.</p>
        <a v-if="account?.invite" class="btn" :class="{ 'btn-primary glow': step === 1 }" :href="account.invite" target="_blank" rel="noopener noreferrer" @click="joined = true">Discord-Server beitreten</a>
        <button v-if="step === 1" class="link" @click="joined = true">Ich bin schon dabei</button>
      </li>
      <li v-if="quick" :class="{ now: step === 2 }">
        <GuidePicture name="discordCode" />
        <h2><b>2</b> Konto verknüpfen</h2>
        <p>Drücke auf den Knopf und bestätige auf der Seite von Discord. Danach öffnet sich das Spiel von selbst. <template v-if="account?.restore === 'ASK'">{{ RESTORE_HINT }}</template></p>
        <button class="btn" :class="{ 'btn-primary glow': step === 2 }" :disabled="busy" @click="login">Mit Discord verknüpfen</button>
        <button class="link" @click="typing = true">Lieber mit einem Code</button>
      </li>
      <li v-if="!quick" :class="{ now: step === 2, done: step > 2 }">
        <GuidePicture name="discordCode" />
        <h2><b>2</b> Code holen</h2>
        <p>Der Code gehört nur zu deinem Spielkonto. Gib ihn niemandem, auch das Team fragt nie danach.</p>
        <template v-if="code">
          <p role="status">Dein Code, gültig bis {{ formatClock(code.expiresAt) }} Uhr:<strong class="code">{{ code.code }}</strong></p>
          <p class="buttons"><button class="btn btn-small" @click="copy">{{ copied ? 'Kopiert' : 'Kopieren' }}</button><button class="btn btn-small" :disabled="busy" @click="renew">Neuer Code</button></p>
        </template>
        <button v-else class="btn" :class="{ 'btn-primary glow': step === 2 }" :disabled="busy" @click="renew">Code holen</button>
        <button v-if="account?.login" class="link" @click="typing = false">Doch direkt über Discord</button>
      </li>
      <li v-if="!quick" :class="{ now: step === 3 }">
        <GuidePicture name="discordCommand" />
        <h2><b>3</b> Code auf Discord eingeben</h2>
        <p>Öffne auf dem Server den Kanal „konto-verknüpfen“ und drücke „Code eingeben“. Oder schreibe in einen beliebigen Kanal <code>/verknuepfen</code> und dahinter den Code.</p>
        <p v-if="step === 3" class="wait" role="status">Warte auf deinen Code … Das Spiel öffnet sich gleich von selbst.</p>
      </li>
    </ol>
    <details>
      <summary>Es klappt nicht?</summary>
      <ul>
        <li>Siehst du auf Discord noch keine Kanäle, nimm zuerst die Regeln des Servers an.</li>
        <li>Ganz neue Discord-Konten dürfen manchmal erst nach einigen Minuten schreiben.</li>
        <li>Ist der Code abgelaufen, hole dir hier einen neuen.</li>
        <li>Ein Discord-Konto gehört immer zu genau einem Spielkonto.</li>
      </ul>
    </details>
    <p class="foot">
      <a v-if="staff" class="btn" href="/admin">Zum Admin-Bereich</a>
      <button class="btn btn-quiet" @click="game.logout">Abmelden</button>
    </p>
    <p class="legal muted"><LegalLinks /></p>
  </main>
</template>

<style scoped>
.gate { height: 100%; overflow: auto; display: grid; align-content: start; justify-items: center; gap: 14px; padding: 24px 16px 32px; }
.logo { mix-blend-mode: lighten; width: min(300px, 70vw); }
h1 { font-size: 24px; text-align: center; }
.lead { max-width: 66ch; text-align: center; font-size: 15px; }
.gift { font-size: 17px; font-weight: 600; text-align: center; color: var(--credits, #7ddc8a); }
ol { display: grid; grid-template-columns: repeat(3, 1fr); gap: 14px; width: min(1080px, 100%); margin: 8px 0 0; padding: 0; list-style: none; }
ol > li { display: grid; align-content: start; justify-items: start; gap: 10px; padding: 14px; background: var(--surface-1); border: 2px solid var(--line); border-radius: var(--radius); }
ol.two { grid-template-columns: repeat(2, 1fr); width: min(720px, 100%); }
li.now { border-color: var(--guide); }
li.done { opacity: 0.75; }
h2 { display: flex; align-items: center; gap: 8px; font-size: 17px; }
h2 b { display: grid; place-items: center; width: 26px; height: 26px; border-radius: 50%; background: var(--brand-red); font: 700 14px var(--font-body); }
.done h2 b { background: var(--mission-working); }
a.btn { text-decoration: none; color: inherit; }
a.btn-primary { color: #fff; }
.code { display: block; margin-top: 4px; font: 700 1.7rem ui-monospace, monospace; letter-spacing: 0.12em; user-select: all; color: #fff; }
.buttons, .foot { display: flex; flex-wrap: wrap; gap: 8px; }
.legal { display: flex; gap: 22px; }
.legal :deep(a) { padding: 6px 0; color: inherit; }
.wait { color: var(--guide); font-weight: 600; }
details { max-width: 66ch; }
summary { cursor: pointer; }
details ul { padding-left: 18px; }
@media (max-width: 860px) { ol, ol.two { grid-template-columns: 1fr; } }
</style>
