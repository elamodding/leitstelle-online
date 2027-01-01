<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../../api'
import { useAdmin } from '../../../store'
import type { DiscordEmoji } from '../../../types'

/** Alle Emojis des Bots mit Bild, Namen und ob sie gerade auf dem Server sind. */
const props = defineProps<{ done?: number }>()
const admin = useAdmin()
const emojis = ref<DiscordEmoji[]>()
const search = ref('')
const show = ref<'all' | 'there' | 'missing' | 'used'>('all')
const SHOW = { all: 'Alle', there: 'Auf dem Server', missing: 'Fehlen noch', used: 'In Bot-Nachrichten' }

const found = computed(() => {
  const text = search.value.trim().toLowerCase().replaceAll(':', '')
  return (emojis.value ?? []).filter(e => (!text || e.name.includes(text) || e.replaces.includes(text))
    && (show.value === 'all' || (show.value === 'used' ? e.replaces.length > 0 : e.there === (show.value === 'there'))))
})
const groups = computed(() => [
  { title: 'Fest', list: found.value.filter(e => !e.moving), all: (emojis.value ?? []).filter(e => !e.moving) },
  { title: 'Bewegt', list: found.value.filter(e => e.moving), all: (emojis.value ?? []).filter(e => e.moving) },
])
const status = (e: DiscordEmoji) => e.there ? 'auf dem Server' : e.gone ? 'auf Discord gelöscht' : 'noch nicht hochgeladen'

watch(() => props.done, async () => {
  emojis.value = await admin.attempt(adminApi.discordEmojis) ?? emojis.value
}, { immediate: true })
</script>

<template>
  <section v-if="emojis" class="emojis" aria-label="Übersicht der Emojis">
    <h3>Alle Emojis</h3>
    <div class="filter">
      <input v-model="search" class="input" type="search" placeholder="Name oder Emoji suchen" aria-label="Emoji suchen" />
      <select v-model="show" class="input" aria-label="Auswahl"><option v-for="(label, key) in SHOW" :key="key" :value="key">{{ label }}</option></select>
    </div>
    <p v-if="!found.length" class="muted">Dazu gibt es kein Emoji.</p>
    <template v-for="g in groups" :key="g.title">
      <template v-if="g.list.length">
        <h4>{{ g.title }} <small>{{ formatNumber(g.all.filter(e => e.there).length) }} von {{ formatNumber(g.all.length) }} auf dem Server</small></h4>
        <ul>
          <li v-for="e in g.list" :key="e.name" :class="{ missing: !e.there }" :title="`:${e.name}: ${status(e)}`">
            <img :src="`/api/v1/admin/discord/art/emojis/${e.file}`" width="48" height="48" loading="lazy" alt="" />
            <span class="name">{{ e.name }}</span>
            <span v-if="e.replaces.length" class="muted">statt {{ e.replaces.join(' ') }}</span>
            <span v-if="!e.there" class="state">{{ e.gone ? 'gelöscht' : 'fehlt noch' }}</span>
          </li>
        </ul>
      </template>
    </template>
  </section>
</template>

<style scoped>
.emojis { display: grid; gap: 10px; }
h3, h4 { margin: 0; }
h4 small { color: var(--text-muted); font-weight: 400; margin-left: 6px; }
.filter { display: flex; flex-wrap: wrap; gap: 8px; }
.filter .input { flex: 1 1 180px; width: auto; }
ul { display: grid; gap: 6px; grid-template-columns: repeat(auto-fill, minmax(124px, 1fr)); list-style: none; margin: 0; max-height: 460px; overflow-y: auto; padding: 0; }
li { align-items: center; border: 1px solid var(--border); border-radius: 6px; display: flex; flex-direction: column; font-size: 12px; gap: 2px; padding: 8px 4px; text-align: center; }
.name { max-width: 100%; overflow-wrap: anywhere; }
.missing img { filter: grayscale(1); opacity: .45; }
.state { color: var(--brand-red); font-weight: 600; }
</style>
