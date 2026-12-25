<script setup lang="ts">
import { ref, useId, watch } from 'vue'
import { adminApi } from '../api'
import type { Named } from '../types'

/** Sucht einen Spieler oder Verbund nach Namen. */
const props = defineProps<{ kind: 'players' | 'alliances'; label: string }>()
const model = defineModel<Named>()
const text = ref(model.value?.name ?? '')
const results = ref<Named[]>([])
const list = useId()
let timer: ReturnType<typeof setTimeout> | undefined

watch(model, (value) => (text.value = value?.name ?? (results.value.length ? text.value : '')))

function search() {
  model.value = undefined
  clearTimeout(timer)
  const wanted = text.value.trim()
  if (!wanted) {
    results.value = []
    return
  }
  timer = setTimeout(async () => {
    const found = await adminApi.targets(wanted).catch(() => undefined)
    if (found && text.value.trim() === wanted) results.value = found[props.kind]
  }, 200)
}

function choose(item: Named) {
  results.value = []
  model.value = item
  text.value = item.name
}
</script>

<template>
  <div class="search" @keydown.esc.stop="results = []">
    <label :for="`${list}-input`">{{ label }}</label>
    <input :id="`${list}-input`" v-model="text" class="input" autocomplete="off" placeholder="Name suchen" @input="search" />
    <ul v-if="results.length" :id="list">
      <li v-for="item in results" :key="item.id"><button type="button" @click="choose(item)">{{ item.name }} <span class="muted">Nr. {{ item.id }}</span></button></li>
    </ul>
    <small v-if="model" class="muted">Ausgewählt: Nr. {{ model.id }}</small>
  </div>
</template>

<style scoped>
.search { position: relative; display: grid; gap: 4px; }
ul { position: absolute; z-index: 1100; top: 100%; left: 0; right: 0; max-height: 240px; overflow: auto; margin: 0; padding: 4px; list-style: none; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); }
li button { width: 100%; padding: 6px 8px; background: none; border: 0; text-align: left; }
li button:hover, li button:focus { background: var(--hover); }
</style>
