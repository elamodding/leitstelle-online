<script setup lang="ts">
import { ref } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import TargetSearch from '../../components/TargetSearch.vue'
import { useAdmin } from '../../store'
import type { AllianceDetail, Named } from '../../types'

const props = defineProps<{ alliance: AllianceDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const source = ref<Named>()

async function merge() {
  const other = source.value
  if (!other || !(await admin.run('Verbünde zusammengelegt.', () => adminApi.mergeAlliance(props.alliance.id, other.id)))) return
  source.value = undefined
  emit('changed')
}

async function dissolve() {
  if (await admin.run('Verbund aufgelöst.', () => adminApi.dissolveAlliance(props.alliance.id))) admin.go('verbuende')
}
</script>

<template>
  <div class="boxes">
    <div class="box">
      <h2>Zusammenlegen</h2>
      <p class="muted">Der gesuchte Verbund geht in „{{ alliance.name }}“ auf.</p>
      <TargetSearch v-model="source" kind="alliances" label="Verbund, der aufgehen soll" />
      <p v-if="source?.id === alliance.id" class="muted">Wähle einen anderen Verbund.</p>
      <div class="actions">
        <ConfirmButton
          title="Zusammenlegen" :disabled="!source || source.id === alliance.id"
          :text="`Mitglieder, Kasse und Gebäude von „${source?.name}“ gehen an „${alliance.name}“. „${source?.name}“ wird aufgelöst, seine Großlagen und ein laufendes Event enden, ohne Erstattung.`"
          @confirm="merge"
        >Zusammenlegen</ConfirmButton>
      </div>
    </div>
    <div class="box">
      <h2>Auflösen</h2>
      <p class="muted">Die Auflösung lässt sich nicht rückgängig machen.</p>
      <div class="actions">
        <ConfirmButton
          title="Verbund auflösen" :word="alliance.tag" :text="`„${alliance.name}“ endgültig auflösen?`" @confirm="dissolve"
        >Verbund auflösen</ConfirmButton>
      </div>
    </div>
  </div>
</template>
