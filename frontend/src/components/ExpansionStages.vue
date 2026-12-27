<script setup lang="ts">
import { computed } from 'vue'
import { stageArt, type ExtensionBlock, type ExtensionState } from '@/lib/construction'

/** Die Stufen eines Blocks als kleine Bilder: gebaut, im Bau oder noch frei. */
const props = defineProps<{ block: ExtensionBlock; progress?: number }>()
const built = computed(() => props.block.stages.filter((s) => s.state === 'built').length)
const left = computed(() => props.block.stages.length - built.value - props.block.stages.filter((s) => s.state === 'building').length)
const LABEL: Record<ExtensionState, string> = { built: 'gebaut', building: 'im Bau', open: 'möglich', locked: 'noch gesperrt' }
</script>

<template>
  <div class="stages">
    <ol>
      <li v-for="(s, n) in block.stages" :key="s.extension.key" :class="s.state" :title="`${s.extension.name}: ${LABEL[s.state]}`">
        <svg viewBox="0 0 64 44" aria-hidden="true">
          <g v-if="stageArt(s.extension) === 'shelf'">
            <path d="M8 6v34M56 6v34M8 16h48M8 28h48M8 40h48" class="line" />
            <path d="M13 9h11v7H13zM27 7h9v9h-9zM41 10h10v6H41zM12 21h14v7H12zM30 19h10v9H30zM43 22h9v6h-9zM14 32h9v8h-9zM26 33h13v7H26zM42 31h10v9H42z" class="fill" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'cell'">
            <path d="M10 5h44v35H10z" class="line" /><path d="M18 5v35M26 5v35M38 5v35M46 5v35M10 14h44" class="line" /><path d="M29 20h6v7h-6z" class="fill" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'bed'">
            <path d="M8 10v30M56 24v16M8 33h48" class="line" /><path d="M12 22h11v8H12zM25 24h30v8H25z" class="fill" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'class'">
            <path d="M12 5h40v19H12zM18 11h18M18 16h11" class="line" /><path d="M8 31h13v4H8zM26 31h13v4H26zM44 31h13v4H44z" class="fill" /><path d="M11 35v6M18 35v6M29 35v6M36 35v6M47 35v6M54 35v6" class="line" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'desk'">
            <path d="M8 8h15v11H8zM25 8h15v11H25zM42 8h15v11H42z" class="fill" /><path d="M5 26h54M11 26v14M53 26v14M15 19v7M32 19v7M49 19v7" class="line" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'radius'">
            <circle v-for="r in n + 1" :key="r" cx="32" cy="22" :r="3 + r * 3.6" class="line" /><circle cx="32" cy="22" r="3" class="fill" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'lift'">
            <path d="M12 6v34M52 6v34M6 40h52M12 27h40" class="line" /><path d="M18 18l4-7h16l6 7h4v7H16v-7z" class="fill" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'power'">
            <path d="M9 9h38v23H9zM47 28h11" class="line" /><path d="M30 11l-9 12h6l-3 8 10-12h-6z" class="fill" /><circle cx="22" cy="36" r="4" class="fill" /><circle cx="35" cy="36" r="4" class="fill" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'boat'">
            <path d="M10 23h44l-7 10H17z" class="fill" /><path d="M24 23v-9h14l5 9M5 38q5-4 9 0t9 0 9 0 9 0 9 0 9 0" class="line" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'container'">
            <path d="M7 10h50v24H7z" class="fill" /><path d="M15 14v16M23 14v16M31 14v16M39 14v16M47 14v16" class="cut" /><path d="M11 39h42M7 10V6" class="line" />
          </g>
          <g v-else-if="stageArt(s.extension) === 'trailer'">
            <path d="M16 11h40v20H16z" class="fill" /><path d="M16 29H5M8 29v8" class="line" /><circle cx="33" cy="34" r="5" class="wheel" /><circle cx="45" cy="34" r="5" class="wheel" />
          </g>
          <g v-else>
            <path d="M5 16L32 4l27 12v24H5z" class="line" /><path d="M14 21h36v19H14z" class="fill" /><path d="M14 27h36M14 33h36" class="cut" />
          </g>
        </svg>
        <span class="mark">{{ s.state === 'built' ? '✓' : n + 1 }}</span>
        <i v-if="s.state === 'building' && progress !== undefined" class="bar" :style="{ width: `${progress * 100}%` }" />
        <span class="sr-only">{{ s.extension.name }}: {{ LABEL[s.state] }}</span>
      </li>
    </ol>
    <p><strong>{{ built }} von {{ block.stages.length }}</strong> gebaut<template v-if="left">, noch {{ left }}-mal erweiterbar</template><template v-else-if="built === block.stages.length">, voll ausgebaut</template></p>
  </div>
</template>

<style scoped>
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
.stages { display: grid; gap: 6px; }
ol { display: grid; grid-template-columns: repeat(auto-fit, minmax(48px, 88px)); gap: 6px; margin: 0; padding: 0; list-style: none; }
li { position: relative; padding: 6px 4px; overflow: hidden; border: 1px dashed var(--line); border-radius: var(--radius); color: var(--text-muted); }
svg { display: block; width: 100%; max-height: 48px; }
.line { fill: none; stroke: currentcolor; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
.fill { fill: currentcolor; opacity: .35; }
.cut { fill: none; stroke: var(--surface-2); stroke-width: 2; }
.wheel { fill: var(--surface-2); stroke: currentcolor; stroke-width: 2.5; }
.mark { position: absolute; top: 3px; right: 3px; min-width: 16px; border-radius: 8px; background: var(--surface-3); font-size: 11px; font-weight: 700; line-height: 16px; text-align: center; }
.built { border: 1px solid var(--fms-2); background: var(--surface-3); color: var(--text); }
.built .fill { fill: var(--accent); opacity: 1; }
.built .cut, .built .wheel { stroke: var(--surface-3); }
.built .wheel { fill: var(--text); }
.built .mark { background: var(--fms-2); color: #10130f; }
.building { border: 1px solid #e0a526; color: #e0a526; }
.building .fill { opacity: .7; }
.open { border-color: var(--accent); }
.bar { position: absolute; bottom: 0; left: 0; height: 4px; background: #e0a526; }
p { margin: 0; font-size: 13px; }
</style>
