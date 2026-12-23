<script setup lang="ts">
import { ref } from 'vue'
import { useAdmin } from '../store'
import CallsignEditor from './texts/CallsignEditor.vue'
import IconList from './texts/IconList.vue'
import TextEditor from './texts/TextEditor.vue'

const TABS = [{ key: 'texts', label: 'Textbausteine' }, { key: 'callsigns', label: 'Funkrufnamen' }, { key: 'icons', label: 'Symbole' }] as const
const admin = useAdmin()
const tab = ref<(typeof TABS)[number]['key']>('texts')
</script>

<template>
  <section class="page">
    <div class="page-head"><h1>Texte und Symbole</h1></div>
    <nav class="tabbar" aria-label="Bereiche">
      <button v-for="item in TABS" :key="item.key" type="button" :aria-pressed="tab === item.key" @click="admin.mayLeave() && (tab = item.key)">{{ item.label }}</button>
    </nav>
    <TextEditor v-if="tab === 'texts'" />
    <CallsignEditor v-else-if="tab === 'callsigns'" />
    <IconList v-else />
  </section>
</template>
