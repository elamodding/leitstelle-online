import { computed, ref, watch } from 'vue'
import { quality } from './quality'

/** Schalter für Animationen, je Gerät. Wer im Betriebssystem weniger Bewegung wünscht, bekommt sie ohnehin nicht. */
const STORE = 'animations'
const CLASS = 'still'
const calm = window.matchMedia('(prefers-reduced-motion: reduce)')
const chosen = ref(localStorage.getItem(STORE) !== 'off')
const calmNow = ref(calm.matches)
calm.addEventListener('change', () => (calmNow.value = calm.matches))
/** Darf sich gerade etwas bewegen? Zum Beobachten in Vorlagen. */
export const motionShown = computed(() => chosen.value && !calmNow.value && quality.value !== 'low')

export const motionOn = () => localStorage.getItem(STORE) !== 'off'
/** Gerade keine Bewegung zeigen, für alles, was nicht über CSS läuft. */
export const isStill = () => !motionOn() || quality.value === 'low' || window.matchMedia('(prefers-reduced-motion: reduce)').matches

export function setMotion(on: boolean) {
  localStorage.setItem(STORE, on ? 'on' : 'off')
  chosen.value = on
  applyMotion()
}
/** Beim Start der Seite noch vor dem ersten Bild. Auch die sparsame Grafik zeigt keine Animationen. */
export function applyMotion() {
  document.documentElement.classList.toggle(CLASS, !motionOn() || quality.value === 'low')
}
watch(quality, applyMotion, { flush: 'sync' })
