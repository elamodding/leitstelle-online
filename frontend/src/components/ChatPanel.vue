<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { mentions, splitMentions } from '@/lib/chat'
import { formatClock, formatDateTime } from '@/lib/format'
import type { ChatMessage } from '@/lib/types'
import BasePanel from './BasePanel.vue'
import RankMark from './RankMark.vue'
import UiIcon from './UiIcon.vue'

const game = useGame()
const manage = ref(false)
const text = ref('')
const recipient = ref<number>()
const sending = ref(false)
/** Name des Flüsterziels, das den Verbund verlassen hat, solange noch ein Text dafür im Feld steht. */
const lost = ref<string>()
let recipientName = ''

const members = computed(() => new Map(game.alliance?.members.map((m) => [m.id, m])))
const names = computed(() => game.alliance?.members.map((m) => m.name) ?? [])
const others = computed(() => game.alliance?.members.filter((m) => !game.isMine({ userId: m.id })) ?? [])
const messages = computed(() =>
  game.shownChat.map((message) => {
    const parts = splitMentions(message.text, names.value)
    return { message, parts, meant: mentions(parts, game.me?.name) }
  }))

const isMember = (id: number) => others.value.some((m) => m.id === id)
const mayDelete = (m: ChatMessage) => game.isMine(m) || (game.can('CHAT') && !m.recipientId)

function whisper(id: number) {
  recipient.value = id
  lost.value = undefined
  input.value?.focus()
}

watch(recipient, (id) => {
  if (id === undefined) return
  recipientName = game.memberName(id)
  lost.value = undefined
})
/** Ein angefangener Text soll ein selbsttätiges Neuladen überstehen. */
watch(text, (value) => (value.trim() ? game.unsaved.add('chat') : game.unsaved.delete('chat')))
onBeforeUnmount(() => game.unsaved.delete('chat'))

// Ein Entwurf gehört zum Verbund, in dem er entstand.
watch(() => game.alliance?.id, () => {
  text.value = ''
  recipient.value = undefined
  lost.value = undefined
  manage.value = false
})
watch(others, () => {
  if (recipient.value === undefined || !game.alliance || isMember(recipient.value)) return
  recipient.value = undefined
  if (text.value.trim()) lost.value = recipientName
  else game.toast(`${recipientName} ist nicht mehr im Verbund.`)
})

async function send() {
  const sent = text.value
  // Ein geflüsterter Text darf nicht durch ein weiteres Enter an alle gehen.
  if (!sent.trim() || sending.value || lost.value) return
  sending.value = true
  const ok = await game.attempt(async () => {
    await api.chat(sent.trim(), recipient.value)
    return true
  })
  sending.value = false
  if (!ok) return
  if (text.value === sent) text.value = ''
  stick = true
}

function discard() {
  text.value = ''
  lost.value = undefined
}

async function remove(id: number) {
  await game.attempt(() => api.deleteChat(id))
}

async function report(id: number) {
  const ok = await game.attempt(async () => {
    await api.reportChat(id)
    return true
  })
  if (ok) game.toast('Nachricht gemeldet', 'success')
}

const list = useTemplateRef<HTMLUListElement>('list')
const input = useTemplateRef<HTMLInputElement>('input')
/** Am Ende bleiben, solange niemand hochgescrollt hat. */
let stick = true

function toEnd() {
  if (stick && list.value) list.value.scrollTop = list.value.scrollHeight
}
function onScroll() {
  const element = list.value
  if (element?.clientHeight) stick = element.scrollHeight - element.scrollTop - element.clientHeight < 24
}
// Auch beim Sichtbarwerden des Reiters auf schmalen Bildschirmen ändert sich die Größe.
const observer = typeof ResizeObserver === 'undefined' ? undefined : new ResizeObserver(toEnd)
watch(list, (element) => {
  observer?.disconnect()
  stick = true
  if (element) {
    observer?.observe(element)
    void nextTick(toEnd)
  }
}, { flush: 'post' })
watch(() => game.shownChat.at(-1)?.id, toEnd, { flush: 'post' })
onBeforeUnmount(() => observer?.disconnect())
</script>

<template>
  <BasePanel title="Chat">
    <template v-if="game.alliance && game.has('chat')" #actions>
      <button class="btn btn-small" :class="{ on: manage }" :aria-pressed="manage" title="Nachrichten verwalten" @click="manage = !manage">Verwalten</button>
      <button
        class="btn btn-small" :aria-pressed="game.chatSound" aria-label="Ton bei neuen Nachrichten"
        :title="game.chatSound ? 'Chat-Ton ist an' : 'Chat-Ton ist aus'" @click="game.toggleChatSound"
      >
        <UiIcon :name="game.chatSound ? 'sound' : 'mute'" />
      </button>
    </template>

    <p v-if="!game.has('chat')" class="empty">Der Chat ist derzeit abgeschaltet.</p>
    <div v-else-if="!game.alliance" class="empty">
      <p>Chatten kannst du mit den Mitgliedern deines Verbunds.</p>
      <button class="btn join" @click="game.dialog = { kind: 'alliance' }">Verbund suchen oder gründen</button>
    </div>
    <div v-else class="chat">
      <div v-if="game.alliance.notice" class="notice">
        <p><span class="sr-only">Mitteilung der Leitung: </span>{{ game.alliance.notice }}</p>
        <button v-if="game.can('NOTICE')" class="btn btn-small" @click="game.dialog = { kind: 'alliance', tab: 'overview' }">Bearbeiten</button>
      </div>

      <ul ref="list" class="messages" aria-label="Nachrichten" @scroll="onScroll">
        <li v-for="{ message, parts, meant } in messages" :key="message.id" :class="{ meant, whisper: message.recipientId }">
          <time class="muted" :datetime="message.createdAt" :title="formatDateTime(message.createdAt)">{{ formatClock(message.createdAt) }}</time>
          <span class="line">
            <template v-if="members.get(message.userId)"><RankMark :points="members.get(message.userId)!.rankPoints" :staff="members.get(message.userId)!.staff" />{{ ' ' }}</template>
            <button v-if="isMember(message.userId)" class="link name" :title="`${message.author} flüstern`" @click="whisper(message.userId)">{{ message.author }}</button>
            <strong v-else class="name">{{ message.author }}</strong>
            <template v-if="message.recipientId">
              <span class="muted"> flüstert an </span>
              <button v-if="isMember(message.recipientId)" class="link name" :title="`${message.recipient} flüstern`" @click="whisper(message.recipientId)">{{ message.recipient }}</button>
              <strong v-else class="name">{{ message.recipient }}</strong>
            </template><span v-if="message.fromDiscord" class="muted"> auf Discord</span>:
            <template v-for="(part, index) in parts" :key="index">
              <mark v-if="part.mention">{{ part.text }}</mark>
              <template v-else>{{ part.text }}</template>
            </template>
          </span>
          <span class="tools">
            <button v-if="message.missionId && game.missions.has(message.missionId)" class="btn btn-small" @click="game.dialog = { kind: 'mission', id: message.missionId }">Zum Einsatz</button>
            <button v-if="!game.isMine(message)" class="link report" title="Nichts mehr von diesem Spieler im Chat lesen" :aria-label="`${message.author} ignorieren`" @click="game.ignorePlayer(message.userId, true)">Ignorieren</button>
            <button v-if="!game.isMine(message)" class="link report" title="Nachricht melden" :aria-label="`Nachricht von ${message.author} melden`" @click="report(message.id)">Melden</button>
            <button v-if="manage && mayDelete(message)" class="btn btn-small" :aria-label="`Nachricht von ${message.author} löschen`" @click="remove(message.id)">Löschen</button>
          </span>
        </li>
        <li v-if="!messages.length" class="empty">Noch keine Nachrichten.</li>
      </ul>

      <p v-if="game.ignored.size" class="ignored">Ausgeblendet: <button v-for="[id, name] in game.ignored" :key="id" class="link" :title="`${name} wieder zeigen`" :aria-label="`${name} nicht mehr ignorieren`" @click="game.ignorePlayer(id, false)">{{ name }} ✕</button></p>
      <div v-if="lost" class="lost" role="alert">
        <p>{{ lost }} ist nicht mehr im Verbund. Dein Text wurde nicht gesendet.</p>
        <button class="btn btn-small" @click="lost = undefined">Für den Verbund behalten</button>
        <button class="btn btn-small" @click="discard">Text verwerfen</button>
      </div>
      <form class="entry" @submit.prevent="send">
        <select v-model="recipient" class="input target" aria-label="Empfänger">
          <option :value="undefined">Verbund</option>
          <option v-for="member in others" :key="member.id" :value="member.id">Flüstern an {{ member.name }}</option>
        </select>
        <input ref="input" v-model="text" class="input" maxlength="500" autocomplete="off" enterkeyhint="send" placeholder="Nachricht schreiben" aria-label="Nachricht" />
        <button class="btn" :disabled="!text.trim() || sending || !!lost">Senden</button>
      </form>
    </div>
  </BasePanel>
</template>

<style scoped>
.on, .on:hover { background: var(--accent-strong); border-color: var(--accent-strong); color: #fff; }
.join { margin-top: 10px; white-space: normal; }
.chat { display: flex; flex-direction: column; height: 100%; }
/* Lange Mitteilungen dürfen die Nachrichten nicht verdrängen. */
.notice { display: flex; flex: none; align-items: flex-start; gap: 8px; max-height: 35%; overflow: auto; padding: 6px 8px; background: var(--surface-3); border-bottom: 1px solid var(--line); color: #fff; }
.notice p { flex: 1; min-width: 0; white-space: pre-wrap; overflow-wrap: anywhere; }
.messages { flex: 1; min-height: 0; overflow: auto; margin: 0; padding: 0; list-style: none; }
li:not(.empty) { display: flex; flex-wrap: wrap; align-items: baseline; gap: 2px 8px; padding: 3px 8px; border-bottom: 1px solid var(--line); }
li.whisper { background: #241a33; font-style: italic; }
li.meant { background: #3d3212; box-shadow: inset 3px 0 var(--fms-3); }
.line { flex: 1 1 160px; min-width: 0; overflow-wrap: anywhere; }
.name { color: #fff; font-weight: 600; }
mark { background: color-mix(in srgb, var(--fms-3) 30%, transparent); color: #fff; border-radius: 2px; white-space: pre-wrap; }
.tools { display: flex; gap: 8px; margin-left: auto; }
.ignored { display: flex; flex: none; flex-wrap: wrap; gap: 2px 8px; max-height: 60px; overflow: auto; margin: 0; padding: 4px 8px; border-top: 1px solid var(--line); color: var(--text-muted); font-size: 12px; }
.report { font-size: 11px; color: var(--text-muted); }
.lost { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; padding: 6px 8px; background: #4a1417; border-top: 1px solid #8c2329; color: #fff; }
.entry { display: flex; flex: none; gap: 4px; padding: 6px; background: var(--surface-2); border-top: 1px solid var(--line); }
.entry .input { min-width: 0; padding: 4px 7px; }
.entry .target { flex: 0 1 34%; width: auto; min-width: 92px; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
</style>
