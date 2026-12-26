import { computed, ref } from 'vue'

/** Schalter für Animationen, je Gerät. Wer im Betriebssystem weniger Bewegung wünscht, bekommt sie ohnehin nicht. */
const STORE = 'animations'
const CLASS = 'still'
const calm = window.matchMedia('(prefers-reduced-motion: reduce)')
const chosen = ref(localStorage.getItem(STORE) !== 'off')
const calmNow = ref(calm.matches)
calm.addEventListener('change', () => (calmNow.value = calm.matches))
/** Darf sich gerade etwas bewegen? Zum Beobachten in Vorlagen. */
export const motionShown = computed(() => chosen.value && !calmNow.value)

export const motionOn = () => localStorage.getItem(STORE) !== 'off'
/** Gerade keine Bewegung zeigen, für alles, was nicht über CSS läuft. */
export const isStill = () => !motionOn() || window.matchMedia('(prefers-reduced-motion: reduce)').matches

export function setMotion(on: boolean) {
  localStorage.setItem(STORE, on ? 'on' : 'off')
  document.documentElement.classList.toggle(CLASS, !on)
  chosen.value = on
}
/** Beim Start der Seite, noch vor dem ersten Bild. */
export function applyMotion() {
  document.documentElement.classList.toggle(CLASS, !motionOn())
}
