<script setup lang="ts">
/** Weihnachtsdeko an der Kopfleiste: Tannengrün mit Lichterkette, und ab und zu fährt ein geschmücktes Löschfahrzeug durch. Eigene Zeichnungen. */
const NEEDLES = Array.from({ length: 30 }, (_, i) => {
  const x = i * 6 + 3
  const y = 3 + Math.sin((x / 180) * Math.PI) * 9
  return `M${x} ${y.toFixed(1)}l-5 5M${x} ${y.toFixed(1)}l5 5M${x} ${y.toFixed(1)}l-3 -4M${x} ${y.toFixed(1)}l3 -4`
}).join('')
/** Lampen hängen unter dem Bogen. Zwei Gruppen leuchten im Wechsel. */
const BULBS = [
  { x: 18, y: 10, color: '#ff4d4d', group: 0 }, { x: 54, y: 16, color: '#ffd43b', group: 1 }, { x: 90, y: 18, color: '#fff3d6', group: 0 },
  { x: 126, y: 16, color: '#ff4d4d', group: 1 }, { x: 162, y: 10, color: '#ffd43b', group: 0 },
]
</script>

<template>
  <div class="trim" aria-hidden="true">
    <svg class="chain" width="100%" height="34">
      <defs>
        <pattern id="trim-green" width="180" height="34" patternUnits="userSpaceOnUse">
          <path d="M0 3Q90 21 180 3" fill="none" stroke="#1f5130" stroke-width="5" />
          <path :d="NEEDLES" fill="none" stroke="#2f7a48" stroke-width="1.6" stroke-linecap="round" />
          <g v-for="b in BULBS" :key="b.x"><rect :x="b.x - 1.5" :y="b.y - 2" width="3" height="4" fill="#111" /><circle :cx="b.x" :cy="b.y + 5" r="3.4" :fill="b.color" opacity="0.35" /></g>
          <path d="M0 1l-7 11 7-3 7 3zM180 1l-7 11 7-3 7 3z" fill="#c4101a" /><circle cx="0" cy="3" r="3.4" fill="#ff4d4d" /><circle cx="180" cy="3" r="3.4" fill="#ff4d4d" />
        </pattern>
        <pattern v-for="g in 2" :id="`trim-light-${g}`" :key="g" width="180" height="34" patternUnits="userSpaceOnUse">
          <template v-for="b in BULBS" :key="b.x"><template v-if="b.group === g - 1"><circle :cx="b.x" :cy="b.y + 5" r="8" :fill="b.color" opacity="0.22" /><circle :cx="b.x" :cy="b.y + 5" r="3.6" :fill="b.color" /></template></template>
        </pattern>
      </defs>
      <rect width="100%" height="34" fill="url(#trim-green)" />
      <rect class="light" width="100%" height="34" fill="url(#trim-light-1)" />
      <rect class="light second" width="100%" height="34" fill="url(#trim-light-2)" />
    </svg>
    <div class="road">
      <svg class="engine" width="92" height="30" viewBox="0 0 92 30">
        <path d="M2 9h56v15H2z" fill="#c4101a" /><path d="M58 6h17l9 9v9H58z" fill="#e3121b" /><path d="M63 9h10l6 6H63z" fill="#cfd4da" />
        <path d="M2 17h82v2.5H2z" fill="#fff" /><path d="M8 5h44M8 8h44M14 5v3M22 5v3M30 5v3M38 5v3M46 5v3" stroke="#adb5bd" stroke-width="1.4" />
        <rect class="blue" x="62" y="3" width="8" height="3" rx="1" fill="#4dabf7" />
        <path d="M60 4Q62 -3 72 2L61 6z" fill="#e3121b" transform="translate(12 1)" /><path d="M72 7h13" stroke="#fff" stroke-width="3" stroke-linecap="round" transform="translate(-1 0)" /><circle cx="85" cy="3" r="2" fill="#fff" />
        <path d="M4 11q7 6 13 0t13 0 13 0 13 0" fill="none" stroke="#2f7a48" stroke-width="1.6" /><g fill="#ffd43b"><circle cx="10" cy="14" r="1.5" /><circle cx="23" cy="9" r="1.5" /><circle cx="36" cy="14" r="1.5" /><circle cx="49" cy="9" r="1.5" /></g>
        <g fill="#111" stroke="#868e96" stroke-width="1.5"><circle cx="16" cy="24.5" r="4.5" /><circle cx="68" cy="24.5" r="4.5" /></g>
      </svg>
    </div>
  </div>
</template>

<style scoped>
.trim { position: absolute; inset: 100% 0 auto; pointer-events: none; }
.chain { display: block; position: relative; z-index: 1; filter: drop-shadow(0 2px 2px rgb(0 0 0 / 45%)); }
.light { animation: twinkle 2.4s ease-in-out infinite; }
.second { animation-delay: -1.2s; }
.road { position: absolute; right: 0; bottom: 100%; left: 0; height: 32px; overflow: hidden; }
.engine { position: absolute; bottom: 1px; left: -100px; animation: drive 45s linear 4s infinite; }
.blue { animation: flash 0.7s steps(1) infinite; }
@keyframes twinkle { 0%, 100% { opacity: 1; } 50% { opacity: 0.1; } }
@keyframes flash { 50% { fill: #1c3d5a; } }
@keyframes drive { 0% { left: -100px; } 30%, 100% { left: 100%; } }
@media (prefers-reduced-motion: reduce) { .light, .blue { animation: none; } .engine { display: none; } }
</style>
