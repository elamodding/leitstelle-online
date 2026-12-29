<script setup lang="ts">
import { computed, ref } from 'vue'
import { useFollow } from '@/follow'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { ownIn, type FollowOffer } from '@/lib/courses'
import { trainingName } from '@/lib/staff'
import type { Member } from '@/lib/types'
import FollowOptions from './FollowOptions.vue'

/** „Danach“ bei einem angemeldeten oder laufenden Lehrgang mit eigenen Leuten: Heimfahrt oder Folgelehrgang. */
const props = defineProps<{ courseId: number; training: string; offers: FollowOffer[]; members: Member[] }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const { able, groups } = useFollow()
const busy = ref(false)
const redraw = ref(0)
const own = computed(() => ownIn({ id: props.courseId }, props.members))
const running = computed(() => game.trainings.find((t) => t.key === props.training))
const options = computed(() => (running.value ? groups(running.value, props.offers, own.value) : []))
const current = computed(() => own.value.find((m) => m.followUp)?.followUp ?? '')
/** Gewählt, steht aber nicht mehr in der Liste, etwa weil die Schule ihn nicht mehr anbietet. */
const lost = computed(() => !!current.value && !options.value.some((g) => g.offers.some((o) => o.training.key === current.value)))
async function change(event: Event) {
  const key = (event.target as HTMLSelectElement).value
  busy.value = true
  const done = await game.attempt(async () => { await api.followUp(props.courseId, key || undefined, props.offers.find((o) => o.training.key === key)?.price); return true })
  busy.value = false
  if (done) {
    const next = game.trainings.find((t) => t.key === key)
    const count = next && running.value ? able(running.value, next, own.value).length : 0
    game.toast(next ? `${count === 1 ? '1 Person bleibt' : `${count} Leute bleiben`} danach für „${next.name}“` : 'Danach geht es heim', 'success')
  } else redraw.value++
  emit('changed')
}
</script>

<template>
  <label v-if="own.length" class="follow">Danach
    <select :key="redraw" class="input" :value="current" :disabled="busy" @change="change">
      <option value="">Heimfahrt</option>
      <option v-if="lost" :value="current">{{ trainingName(current, game.trainings) }}</option>
      <FollowOptions :groups="options" />
    </select>
  </label>
</template>

<style scoped>
.follow { display: flex; align-items: center; gap: 8px; text-align: left; }
.follow .input { flex: 1 1 auto; min-width: 0; max-width: 340px; }
</style>
