/** Schalter für Animationen, je Gerät. Wer im Betriebssystem weniger Bewegung wünscht, bekommt sie ohnehin nicht. */
const STORE = 'animations'
const CLASS = 'still'

export const motionOn = () => localStorage.getItem(STORE) !== 'off'
/** Gerade keine Bewegung zeigen, für alles, was nicht über CSS läuft. */
export const isStill = () => !motionOn() || window.matchMedia('(prefers-reduced-motion: reduce)').matches

export function setMotion(on: boolean) {
  localStorage.setItem(STORE, on ? 'on' : 'off')
  document.documentElement.classList.toggle(CLASS, !on)
}
/** Beim Start der Seite, noch vor dem ersten Bild. */
export function applyMotion() {
  document.documentElement.classList.toggle(CLASS, !motionOn())
}
