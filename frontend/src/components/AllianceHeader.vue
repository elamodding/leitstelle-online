<script setup lang="ts">
import { allianceImageUrl } from '@/lib/alliance'
import type { AllianceLook } from '@/lib/types'

/** Kopf eines Verbunds: Banner, Logo, Name, Kürzel und Motto. Knöpfe kommen in den Inhalt. */
defineProps<{ item: AllianceLook & { name: string; tag: string }; large?: boolean }>()
</script>

<template>
  <header class="look" :class="{ large }" :style="{ '--own': item.color }">
    <img v-if="item.banner" class="banner" :src="allianceImageUrl(item.banner)" alt="" loading="lazy" />
    <div class="line">
      <img v-if="item.logo" class="logo" :src="allianceImageUrl(item.logo)" :alt="`Logo von ${item.name}`" loading="lazy" />
      <span v-else class="logo blank" aria-hidden="true">{{ item.tag }}</span>
      <div class="names">
        <div><strong>{{ item.name }}</strong> <span class="muted">[{{ item.tag }}]</span></div>
        <span v-if="item.motto" class="motto">{{ item.motto }}</span>
      </div>
      <slot />
    </div>
  </header>
</template>

<style scoped>
.look { display: grid; border-left: 3px solid var(--own); background: var(--surface-1); border-radius: var(--radius); overflow: hidden; }
.banner { width: 100%; aspect-ratio: 3; max-height: 220px; object-fit: cover; }
.line { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; padding: 10px; }
.logo { flex: none; width: 52px; height: 52px; object-fit: contain; }
.blank { display: grid; place-items: center; background: var(--surface-3); border-radius: var(--radius); font: 700 16px var(--font-head); }
.names { display: grid; flex: 1 1 160px; min-width: 0; overflow-wrap: anywhere; }
.names strong { font: 700 20px/1.2 var(--font-head); }
.motto { color: var(--text-muted); }
/* Startseite des eigenen Verbunds: Der Name steht im Bild. */
.large { position: relative; align-items: end; min-height: 200px; border-left: 0; border-bottom: 3px solid var(--own); background: linear-gradient(110deg, var(--surface-3), color-mix(in srgb, var(--own) 45%, var(--surface-1))); }
.large .banner { position: absolute; inset: 0; height: 100%; max-height: none; aspect-ratio: auto; }
.large .line { position: relative; gap: 16px; padding: 60px 18px 16px; background: linear-gradient(transparent, rgb(0 0 0 / 82%)); }
.large .logo { width: 92px; height: 92px; font-size: 26px; }
.large .names strong { color: #fff; font-size: 32px; }
.large .names .muted, .large .motto { color: #dee2e6; font-size: 16px; }
@media (max-width: 600px) { .large { min-height: 150px; } .large .logo { width: 60px; height: 60px; font-size: 18px; } .large .names strong { font-size: 23px; } }
</style>
