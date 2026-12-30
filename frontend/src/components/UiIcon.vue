<script setup lang="ts">
/** Zeichen für Schaltflächen ohne Text, im selben Strich wie die Karten-Icons. Der Knopf braucht ein `aria-label`. */
const PATHS = {
  close: 'M6 6l12 12M18 6 6 18',
  plus: 'M12 5v14M5 12h14',
  search: 'M10.5 4a6.5 6.5 0 1 1 0 13 6.5 6.5 0 0 1 0-13zM15.5 15.5 20 20',
  sound: 'M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM15.5 9a4.5 4.5 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11',
  mute: 'M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM16 9.5l5 5M21 9.5l-5 5',
  fullscreen: 'M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5',
  next: 'M4 5l7 7-7 7M12.5 5l7 7-7 7',
  left: 'M19 12H5M11 6l-6 6 6 6',
  right: 'M5 12h14M13 6l6 6-6 6',
  wrench: 'M20.5 7.5a5 5 0 0 1-6.6 5.4L7 19.8a2.1 2.1 0 0 1-3-3l6.9-6.9A5 5 0 0 1 17 3.5l-3 3 .6 2.9 2.9.6z',
  up: 'M6 15l6-6 6 6',
  down: 'M6 9l6 6 6-6',
  refresh: 'M19.5 12a7.5 7.5 0 1 1-2.3-5.4M19.5 3.5v4h-4',
  share: 'M12 15V4M8 7.5 12 3.5l4 4M5 12v8h14v-8',
  grip: 'M9 5.5v.01M15 5.5v.01M9 12v.01M15 12v.01M9 18.5v.01M15 18.5v.01',
  filter: 'M4 6h16M7 12h10M10 18h4',
  play: 'M7 4.5l12 7.5-12 7.5z',
  run: 'M14.5 4.5a1.5 1.5 0 1 0 .01 0M6 10.5l3.5-2.5 4 1-2.5 5 3.5 2.5-1 4.5M11 14l-2 3.5H5M13.5 9l2 3h3.5',
  deck: 'M3.5 5.5h17v13h-17zM7 9h2v2H7zM11 9h2v2h-2zM15 9h2v2h-2zM7 13h2v2H7zM11 13h2v2h-2zM15 13h2v2h-2z',
  pause: 'M8 5v14M16 5v14',
  map: 'M3.5 6.5 9 4l6 2.5L20.5 4v13.5L15 20l-6-2.5L3.5 20zM9 4v13.5M15 6.5V20',
  missions: 'M12 3.5 21.5 20h-19zM12 10v4.5M12 17v.01',
  stations: 'M4 20V9.5L12 4l8 5.5V20zM9 20v-6h6v6',
  radio: 'M8 9.5h8V20H8zM10 9.5V3.5M11 13h2M11 16.5h2M17.5 5a4 4 0 0 1 2 3.5',
  chat: 'M4 5h16v11h-9l-4.5 4v-4H4zM8 9h8M8 12.5h5',
  gift: 'M4 10h16v10H4zM3 7h18v3H3zM12 7v13M12 7C9 7 7.5 5.8 8 4.4c.7-1.7 3.4-.6 4 2.6.6-3.2 3.3-4.3 4-2.6.5 1.4-1 2.6-4 2.6z',
  calendar: 'M4 6h16v14H4zM4 10.5h16M8 3.5V7M16 3.5V7M9 15.5l2 2 4-4',
  bolt: 'M13.5 3 5 13.5h6L10 21l9-11h-6.5z',
  school: 'M2.5 9 12 4.5 21.5 9 12 13.5zM6.5 11v5c1.5 1.6 3.4 2.4 5.5 2.4s4-.8 5.5-2.4v-5M21.5 9v6',
  bell: 'M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15zM10 21h4',
  chart: 'M4 20h16M7 20v-7M12 20V5M17 20v-10',
  palette: 'M12 3.5a8.5 8.5 0 1 0 0 17c1.6 0 2-1 1.6-2.2-.5-1.5.4-2.8 2-2.8h2.2c1.8 0 2.7-1.4 2.7-3.5 0-4.7-3.8-8.5-8.5-8.5zM8 9v.01M12.5 7.5v.01M7.5 13.5v.01',
  people: 'M9 11.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20c0-4 2.9-6 6.5-6s6.5 2 6.5 6M16 5a3.5 3.5 0 0 1 0 6.4M18 14.5c2.2.8 3.5 2.7 3.5 5.5',
  mail: 'M3.5 6h17v12.5h-17zM4 6.5l8 6.5 8-6.5',
  help: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.7.3-1 .8-1 1.7M12 17v.01',
  shield: 'M12 3l7.5 2.5v6c0 4.5-3 7.7-7.5 9.5-4.5-1.8-7.5-5-7.5-9.5v-6z',
  windows: 'M3.5 4.5h7v15h-7zM13.5 4.5h7v6h-7zM13.5 13.5h7v6h-7z',
  person: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 21c0-4.5 3.4-7 7.5-7s7.5 2.5 7.5 7',
  coins: 'M12 11c4.4 0 7.5-1.3 7.5-3.3S16.4 4.5 12 4.5 4.5 5.8 4.5 7.7 7.6 11 12 11zM4.5 7.7v4.3c0 2 3.1 3.3 7.5 3.3s7.5-1.3 7.5-3.3V7.7M4.5 12v4.3c0 2 3.1 3.2 7.5 3.2s7.5-1.2 7.5-3.2V12',
  rules: 'M5 3.5h14v17H5zM8.5 8h7M8.5 12h7M8.5 16h4',
  star: 'M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9-4.3-4.1 5.9-.8z',
  target: 'M12 3.5a8.5 8.5 0 1 0 8.5 8.5M12 8a4 4 0 1 0 4 4M12 12l5-5M17 7V3.5L20.5 7z',
  hide: 'M4 4l16 16M9.9 6.2A9.6 9.6 0 0 1 12 6c5 0 8.3 4 9.5 6-.6 1-1.6 2.4-3 3.6M6.3 7.8C4.4 9.1 3.2 10.9 2.5 12c1.2 2 4.5 6 9.5 6 1.5 0 2.9-.4 4.1-1M10 10.2a2.7 2.7 0 0 0 3.8 3.8',
  show: 'M2.5 12c1.2-2 4.5-6 9.5-6s8.3 4 9.5 6c-1.2 2-4.5 6-9.5 6s-8.3-4-9.5-6zM12 14.7a2.7 2.7 0 1 0 0-5.4 2.7 2.7 0 0 0 0 5.4z',
  sliders: 'M4 7h9M17 7h3M4 17h3M11 17h9M15 4.5v5M9 14.5v5',
  flag: 'M6 21V4M6 4.5h12l-3 4 3 4H6',
  exit: 'M10 4H4.5v16H10M9 12h11.5M16.5 8l4 4-4 4',
}
defineProps<{ name: keyof typeof PATHS; size?: number }>()
</script>

<template>
  <svg class="ui-icon" viewBox="0 0 24 24" :width="size ?? 15" :height="size ?? 15" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path :d="PATHS[name]" /></svg>
</template>

<style>
.ui-icon { display: inline-block; vertical-align: -0.16em; }
</style>
