<script setup lang="ts">
import PageTitle from '../components/PageTitle.vue'
import TabBar from '../components/TabBar.vue'
import { useTab } from '../tabs'
import CallsignEditor from './texts/CallsignEditor.vue'
import IconList from './texts/IconList.vue'
import TextEditor from './texts/TextEditor.vue'
import PlayerVideos from './texts/PlayerVideos.vue'
import VideoUpload from './texts/VideoUpload.vue'

const { tabs, tab, open } = useTab('texte')
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <TabBar :tabs="tabs" :tab="tab" @open="open($event as typeof tab)" />
    <TextEditor v-if="tab === 'bausteine'" />
    <CallsignEditor v-else-if="tab === 'funkrufnamen'" />
    <IconList v-else-if="tab === 'symbole'" />
    <template v-else><VideoUpload /><PlayerVideos /></template>
  </section>
</template>
