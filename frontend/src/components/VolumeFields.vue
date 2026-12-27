<script setup lang="ts">
import { onUnmounted, ref } from 'vue'
import { useGame } from '@/game'
import { hornTones } from '@/lib/siren'
import { bus, playAlert, playChat, playEffect, sampleOf, startRinging, volumes } from '@/lib/sound'
import { CHANNELS, MAX_VOLUME, type Channel } from '@/lib/volume'
import { playCall, silence, speak } from '@/speech'
import { hangUp, tell, unlock } from '@/telephone'

/** Ein Regler je Art von Ton. Alles wirkt sofort und nur auf diesem Gerät. */
const game = useGame()
const shown = CHANNELS.filter(({ key }) => (key === 'phone' ? game.has('phoneVoice') : (key !== 'voice' && key !== 'ambience') || game.has('radioVoice')))
let stop: (() => void) | undefined
const playing = ref<Channel>()

/** Zu diesen Sätzen gibt es Aufnahmen. */
const CONTROL = 'Hier Leitstelle, kommen.'
const REPORT = 'Es qualmt mehr, als es brennt. Der Trupp geht mit Atemschutz und Schnellangriff ran.'

function horns() {
  const own = sampleOf('horn-air') ?? sampleOf('horn-electric')
  const target = bus('horn')
  const now = target.context.currentTime + 0.03
  if (own) return void hornTones(target.context, target, 'air', now, now + Math.min(4, own.buffer.duration), own)
  hornTones(target.context, target, 'electric', now, now + 1.2)
  hornTones(target.context, target, 'air', now + 1.5, now + 3)
}

function test(channel: Channel) {
  stop?.()
  stop = undefined
  playing.value = channel
  if (channel === 'master' || channel === 'missions') playAlert(channel)
  else if (channel === 'ring') stop = startRinging(true)
  else if (channel === 'call') playCall()
  else if (channel === 'chat') playChat()
  else if (channel === 'horn') horns()
  else if (channel === 'effects') playEffect(sampleOf('alarm') ? 'alarm' : 'done')
  else if (channel === 'phone') {
    unlock()
    void tell([{ text: 'Hier brennt es, bitte kommen Sie schnell!', speaker: 'FEMALE', seed: 0 }], true)
  }
  else if (channel === 'voice') void speak(CONTROL, { control: true }, true)
  else void speak(REPORT, { ambience: true }, true)
}
onUnmounted(() => {
  stop?.()
  if (playing.value === 'phone') hangUp()
  if (playing.value === 'voice' || playing.value === 'ambience') silence()
})
const reset = () => { for (const { key } of CHANNELS) volumes[key] = 100 }
</script>

<template>
  <fieldset class="volumes">
    <legend>Lautstärke (nur auf diesem Gerät)</legend>
    <div v-for="c in shown" :key="c.key" class="line" :class="{ all: c.key === 'master' }">
      <label :for="`volume-${c.key}`">{{ c.label }}</label>
      <input :id="`volume-${c.key}`" v-model.number="volumes[c.key]" type="range" min="0" :max="c.key === 'master' ? 100 : MAX_VOLUME" step="5" :aria-valuetext="`${volumes[c.key]} Prozent`" />
      <output :for="`volume-${c.key}`">{{ volumes[c.key] ? `${volumes[c.key]} %` : 'aus' }}</output>
      <button type="button" class="btn btn-small" :aria-label="`${c.label} probehören`" :disabled="c.key === 'effects' && !sampleOf('alarm') && !sampleOf('done')" @click="test(c.key)">Anhören</button>
      <small v-if="c.hint" class="muted">{{ c.hint }}</small>
    </div>
    <button type="button" class="btn btn-small" @click="reset">Alle auf 100 %</button>
  </fieldset>
</template>

<style scoped>
.volumes { display: grid; gap: 8px; justify-items: start; margin: 0; padding: 12px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 6px; font-weight: 600; }
.line { display: grid; grid-template-columns: minmax(0, 210px) minmax(80px, 1fr) 52px auto; align-items: center; gap: 4px 12px; width: 100%; }
.line input { width: 100%; accent-color: var(--accent); }
.line output { text-align: right; font-variant-numeric: tabular-nums; }
.line small { grid-column: 1 / -1; }
.all { padding-bottom: 8px; border-bottom: 1px solid var(--line); font-weight: 600; }
.all small { font-weight: 400; }
@media (max-width: 560px) { .line { grid-template-columns: 1fr 52px auto; } .line label { grid-column: 1 / -1; } }
</style>
