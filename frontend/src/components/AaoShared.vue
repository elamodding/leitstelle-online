<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { describePreset, textOn } from '@/lib/aao'
import { api } from '@/lib/api'
import { ORG_NAMES } from '@/lib/orgs'
import type { SharedAao } from '@/lib/types'

/** Vorlagen, die Verbund und Freunde freigegeben haben. */
const game = useGame()
const list = ref<SharedAao[]>()
const failed = ref(false)
const busy = ref(false)
const search = ref('')
let latest = 0

async function load() {
  const id = ++latest
  try {
    const result = await api.sharedAao()
    if (id !== latest) return
    list.value = result
    failed.value = false
  } catch {
    if (id === latest) failed.value = !list.value
  }
}
onMounted(load)
watch([() => game.aaoShared, () => game.connected, () => game.aao, () => game.alliance?.members.map((m) => m.id).join()], () => void load())

const describe = (p: SharedAao) => describePreset(p.items, game.vehicleRoles, game.vehicleTypes)
const found = computed(() => {
  const text = search.value.trim().toLowerCase()
  return (list.value ?? []).filter((p) => !text || [p.name, p.folder, p.owner, describe(p), ...p.words, ...p.orgs.map((o) => ORG_NAMES[o])].some((t) => t.toLowerCase().includes(text)))
})
const owners = computed(() => {
  const groups = new Map<number, SharedAao[]>()
  for (const p of found.value) groups.set(p.ownerId, [...(groups.get(p.ownerId) ?? []), p])
  return [...groups.values()]
})
const open = (presets: SharedAao[]) => presets.filter((p) => !p.followed)

async function adopt(presets: SharedAao[], follow: boolean) {
  if (busy.value || !presets.length) return
  busy.value = true
  const result = await game.attempt(() => api.adoptAao(presets.map((p) => p.id), follow))
  busy.value = false
  if (result) {
    game.apply({ type: 'aao.updated', at: '', data: result })
    const what = presets.length === 1 ? `„${presets[0]!.name}“` : `${presets.length} Vorlagen`
    game.toast(follow ? `Du folgst jetzt ${what} von ${presets[0]!.owner}.` : `${what} ${presets.length === 1 ? 'steht' : 'stehen'} jetzt bei deinen Vorlagen.`, 'success')
  }
  if (!result) await load()
}
</script>

<template>
  <p class="text muted">
    Mit „Folgen“ bleibt die Vorlage auf dem Stand des Besitzers: Ändert sich dort etwas, ändert es sich auch bei dir. Taste, Gruppe, „Nur auffüllen“ und
    „Sofort alarmieren“ stellst du selbst ein. Mit „Kopieren“ gehört die Vorlage dir, und du kannst alles ändern.
  </p>
  <p v-if="failed" class="empty">Die Vorlagen lassen sich gerade nicht laden. <button class="btn btn-small" @click="load">Noch einmal versuchen</button></p>
  <p v-else-if="!list" class="empty">Wird geladen …</p>
  <p v-else-if="!list.length" class="empty">
    Hier hat noch niemand eine Vorlage freigegeben. Mach den Anfang: Unter „Meine Vorlagen“ stellst du bei jeder Vorlage ein, wer sie sehen darf.
  </p>
  <template v-else>
    <p v-if="list.length > 5" class="text"><input v-model="search" class="input search" type="search" placeholder="Suchen: Name, Spieler, Fahrzeug …" aria-label="Freigegebene Vorlagen suchen" /></p>
    <p v-if="!found.length" class="empty">Nichts gefunden.</p>
    <section v-for="presets in owners" :key="presets[0]!.ownerId">
      <header>
        <h3>{{ presets[0]!.owner }} <small v-if="presets[0]!.friend" class="muted">Freund</small></h3>
        <button v-if="open(presets).length > 1 && open(presets).length <= 50" class="btn btn-small" :disabled="busy" @click="adopt(open(presets), true)">Allen {{ open(presets).length }} folgen</button>
      </header>
      <div v-for="p in presets" :key="p.id" class="preset">
        <div class="main">
          <span class="chip" :style="{ background: p.color, color: textOn(p.color) }">{{ p.name }}</span>
          <small v-if="p.folder" class="muted">Gruppe {{ p.folder }}</small>
          <p>{{ describe(p) }}</p>
          <small v-if="p.words.length || p.orgs.length" class="muted">Passt zu {{ [p.orgs.map((o) => ORG_NAMES[o]).join(', '), p.words.map((w) => `„${w}“`).join(', ')].filter(Boolean).join(': ') }}</small>
        </div>
        <div class="actions">
          <span v-if="p.followed" class="muted">Du folgst ihr</span>
          <button v-else class="btn btn-small btn-primary" :disabled="busy" :aria-label="`${p.name} folgen`" @click="adopt([p], true)">Folgen</button>
          <button class="btn btn-small" :disabled="busy" :aria-label="`${p.name} kopieren`" @click="adopt([p], false)">Kopieren</button>
        </div>
      </div>
    </section>
  </template>
</template>

<style scoped>
.text { padding: 10px; }
.search { width: min(100%, 360px); }
section { padding: 0 10px 14px; }
header { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; padding: 6px 0; border-bottom: 1px solid var(--line); }
h3 { font-size: 15px; }
.preset { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 16px; padding: 9px 0; border-bottom: 1px solid var(--line); }
.main { flex: 1 1 260px; min-width: 0; }
.main p { margin: 5px 0 0; }
.main small { margin-left: 6px; }
.main p + small { display: block; margin: 3px 0 0; }
.chip { padding: 2px 8px; border-radius: var(--radius); font-weight: 600; }
.actions { display: flex; align-items: center; gap: 6px; }
</style>
