<script setup lang="ts">
import { computed } from 'vue'
import { PINGS, splitRole } from '../../../discord'
import type { DiscordClips } from '../../../types'

/** Kanal, Benachrichtigung, Text und Takt einer Meldung über Neues aus sozialen Netzwerken. */
const form = defineModel<DiscordClips>({ required: true })
const props = defineProps<{ own: string; channels?: { id: string; name: string }[]; roles: Record<string, string>; hint: string }>()
/** Ein gelöschter Kanal bleibt sichtbar, sonst stünde das Feld leer da. */
const gone = computed(() => form.value.channel !== '' && !props.channels?.some((c) => c.id === form.value.channel))
</script>

<template>
  <label class="field">Kanal
    <select v-model="form.channel" class="input">
      <option value="">Eigener Kanal „{{ own }}“</option>
      <option v-for="c in channels" :key="c.id" :value="c.id">{{ c.name }}</option>
      <option v-if="gone" :value="form.channel">Nicht gefundener Kanal</option>
    </select>
  </label>
  <label class="field">Benachrichtigen
    <select v-model="form.ping" class="input">
      <option value="">Niemanden</option>
      <option v-for="key in PINGS" :key="key" :value="key">Rolle {{ splitRole(roles[key] ?? key).name }}</option>
      <option value="here">@here, alle, die online sind</option>
      <option value="everyone">@everyone, alle</option>
    </select>
  </label>
  <label class="field">Text <textarea v-model="form.text" class="input" rows="6" maxlength="1500" required /></label>
  <p class="muted">{{ hint }}</p>
  <label class="field">Nachsehen alle … Minuten <input v-model.number="form.minutes" class="input" type="number" min="5" max="1440" required /></label>
</template>
