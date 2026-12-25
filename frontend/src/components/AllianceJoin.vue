<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api, ApiError } from '@/lib/api'
import type { AllianceSummary } from '@/lib/types'
import AllianceCard from './AllianceCard.vue'

/** Beitrittsseite eines Verbunds, das Ziel des Knopfs unter seiner Werbung. */
const props = defineProps<{ id: number }>()
const emit = defineEmits<{ leave: [] }>()
const game = useGame()
const item = ref<AllianceSummary>()
const error = ref('')

onMounted(async () => {
  try {
    item.value = await api.alliance(props.id)
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Der Verbund ließ sich nicht laden.'
  }
})
</script>

<template>
  <div class="pane">
    <AllianceCard v-if="item" :item="item" open />
    <p v-if="error" class="empty">{{ error }}</p>
    <p v-if="item && game.alliance">Du gehörst schon zu {{ game.alliance.name }} [{{ game.alliance.tag }}]. Verlasse ihn zuerst, wenn du wechseln möchtest.</p>
    <div><button class="btn" @click="emit('leave')">{{ game.alliance ? 'Zu deinem Verbund' : 'Andere Verbünde ansehen' }}</button></div>
  </div>
</template>
