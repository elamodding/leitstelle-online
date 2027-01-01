<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import RightBox from '../../components/RightBox.vue'
import { useAdmin } from '../../store'
import type { ListedClinicGroup } from '../../types'

/** Klinikgruppen der Spieler: unpassende Namen ändern oder Gruppen auflösen. */
const admin = useAdmin()
const groups = ref<ListedClinicGroup[]>()
const search = ref('')
const editing = ref<{ id: number; name: string }>()
const removing = ref<number>()
const shown = (g: ListedClinicGroup) => `${g.name} ${g.owner} ${g.clinics.join(' ')}`.toLowerCase().includes(search.value.trim().toLowerCase())

onMounted(async () => { groups.value = await admin.attempt(adminApi.clinicGroups) })
async function run(action: () => Promise<ListedClinicGroup[]>, done: string) {
  const list = await admin.attempt(action)
  if (!list) return
  groups.value = list
  editing.value = undefined
  removing.value = undefined
  admin.notify(done)
}
</script>

<template>
  <div class="box">
    <RightBox right="MODERATION_REPORTS">
      <p>Spieler und Verbünde verbinden ihre Kliniken unter einem eigenen Namen. Passt ein Name nicht, kannst du ihn ändern oder die Gruppe auflösen. Die Kliniken bleiben dabei erhalten.</p>
      <label v-if="groups?.length" class="field">Suchen <input v-model="search" type="search" class="input" placeholder="Name, Spieler, Verbund oder Klinik" /></label>
      <ul v-if="groups?.length">
        <li v-for="g in groups.filter(shown)" :key="g.id">
          <form v-if="editing?.id === g.id" @submit.prevent="run(() => adminApi.renameClinicGroup(g.id, editing!.name), 'Name geändert')">
            <input v-model="editing.name" class="input" aria-label="Neuer Name" required minlength="3" maxlength="50" />
            <button class="btn btn-small btn-primary">Speichern</button><button type="button" class="btn btn-small" @click="editing = undefined">Abbrechen</button>
          </form>
          <template v-else>
            <span class="who"><strong>{{ g.name }}</strong><small class="muted">{{ g.alliance ? 'Verbund' : 'Spieler' }} {{ g.owner }} · {{ g.clinics.join(', ') }}</small></span>
            <template v-if="removing === g.id"><span>Wirklich auflösen?</span>
              <button class="btn btn-small btn-primary" @click="run(() => adminApi.dissolveClinicGroup(g.id), 'Klinikgruppe aufgelöst')">Auflösen</button><button class="btn btn-small" @click="removing = undefined">Behalten</button></template>
            <template v-else><button class="btn btn-small" @click="editing = { id: g.id, name: g.name }">Umbenennen</button><button class="btn btn-small" @click="removing = g.id">Auflösen</button></template>
          </template>
        </li>
      </ul>
      <EmptyNote v-else-if="groups" icon="stations" title="Noch keine Klinikgruppen">Verbindet ein Spieler seine Kliniken, steht die Gruppe hier.</EmptyNote>
    </RightBox>
  </div>
</template>

<style scoped>
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li, form { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; }
li { padding: 8px 12px; border-radius: var(--radius); background: var(--surface-3); }
form { flex: 1; }
form .input, .who { flex: 1 1 240px; min-width: 0; overflow-wrap: anywhere; }
small { display: block; }
</style>
