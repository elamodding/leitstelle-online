<script setup lang="ts">
import { computed, ref } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { ContentKind } from '../../types'

/** Ein- und Ausschalten geht bei allen Arten, die Vergütung nur bei Einsätzen. */
const props = defineProps<{ kind: ContentKind; keys: string[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const percent = ref<number | string>('')
const valid = computed(() => {
  const value = Number(percent.value)
  return Number.isInteger(value) && value !== 0 && value >= -90 && value <= 500
})

async function apply(change: { creditsPercent?: number; active?: boolean }) {
  const done = await admin.run('Inhalte geändert.', async () => {
    await adminApi.bulkContent(props.kind, { keys: props.keys, ...change })
    await admin.loadChoices()
  })
  if (done) emit('changed')
}
</script>

<template>
  <div class="box">
    <div class="actions">
      <strong>{{ keys.length }} ausgewählt</strong>
      <ConfirmButton title="Aktivieren" :text="`${keys.length} Einträge aktivieren?`" @confirm="apply({ active: true })">Aktivieren</ConfirmButton>
      <ConfirmButton title="Deaktivieren" :text="`${keys.length} Einträge deaktivieren?`" @confirm="apply({ active: false })">Deaktivieren</ConfirmButton>
      <template v-if="kind === 'mission-templates'">
        <label class="check">Credits in % <input v-model="percent" class="input percent" type="number" min="-90" max="500" step="1" /></label>
        <ConfirmButton
          title="Credits ändern" :disabled="!valid" :text="`Credits von ${keys.length} Einsätzen um ${percent} % ändern?`"
          @confirm="apply({ creditsPercent: Number(percent) })"
        >Credits ändern</ConfirmButton>
      </template>
    </div>
  </div>
</template>

<style scoped>
.percent { width: 90px; }
</style>
