<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { useAllianceAction } from '@/composables/alliance'
import { api } from '@/lib/api'
import type { AllianceProfile } from '@/lib/types'
import AllianceHeader from './AllianceHeader.vue'
import AlliancePictures from './AlliancePictures.vue'
import FormatField from './FormatField.vue'

/** Name, Aussehen, Texte und Aufnahme des eigenen Verbunds. */
const emit = defineEmits<{ saved: [] }>()
const game = useGame()
const { busy, update } = useAllianceAction()

/** Ein Entwurf, damit Live-Änderungen die Eingabe nicht überschreiben. */
const draft = (): AllianceProfile => {
  const { name, tag, description, rules, color, motto, welcome, applications } = game.alliance!
  return { name, tag, description, rules, color, motto, welcome, applications }
}
const profile = ref(draft())

async function save() {
  if (!await update(() => api.saveAllianceProfile(profile.value))) return
  game.toast('Verbund gespeichert', 'success')
  emit('saved')
}
</script>

<template>
  <div v-if="game.alliance" class="pane">
    <h3>So sieht euer Verbund aus</h3>
    <AllianceHeader large :item="{ ...profile, logo: game.alliance.logo, banner: game.alliance.banner }" />
    <AlliancePictures :search="game.has('imageSearch') && game.has('graphicPacks')" :logo="game.alliance.logo" :banner="game.alliance.banner" :busy="busy" @upload="(kind, file) => update(() => api.uploadAllianceImage(kind, file))" @remove="(kind) => update(() => api.removeAllianceImage(kind))" @fail="game.toast($event, 'error')" />
    <form class="fields" @submit.prevent="save">
      <label class="field">Name <input v-model="profile.name" class="input" required minlength="3" maxlength="40" /></label>
      <label class="field">Kürzel <input v-model="profile.tag" class="input" required pattern="[\p{L}\p{N}]{2,6}" maxlength="6" title="2 bis 6 Buchstaben oder Ziffern" /></label>
      <label class="field">Motto <input v-model="profile.motto" class="input" maxlength="80" placeholder="Ein kurzer Satz unter dem Namen" /></label>
      <label class="field">Farbe <input v-model="profile.color" class="color" type="color" /></label>
      <label class="field">Beschreibung <textarea v-model="profile.description" class="input" rows="4" maxlength="1000" /></label>
      <FormatField v-model="profile.rules" class="wide" label="Regeln" :rows="12" :maxlength="4000" />
      <label class="field">Begrüßung, geht neuen Mitgliedern ins Postfach <textarea v-model="profile.welcome" class="input" rows="3" maxlength="1000" /></label>
      <label><input v-model="profile.applications" type="checkbox" /> Spieler können sich bewerben</label>
      <div class="row">
        <button class="btn btn-primary" :disabled="busy">Speichern</button>
      </div>
    </form>
  </div>
</template>

<style scoped>
.fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(340px, 100%), 1fr)); gap: 14px; align-items: start; }
.fields > .row, .wide { grid-column: 1 / -1; }
.color { width: 64px; height: 32px; padding: 2px; background: var(--surface-3); border: 1px solid var(--line); border-radius: var(--radius); }
</style>
