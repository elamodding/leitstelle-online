let context: AudioContext | undefined

/** Kurzer Zweiton für neue Einsätze. Browser erlauben Ton erst nach einer Eingabe des Nutzers. */
export function playAlert() {
  context ??= new AudioContext()
  if (context.state === 'suspended') void context.resume()
  const start = context.currentTime
  for (const [i, frequency] of [660, 880].entries()) {
    const oscillator = context.createOscillator()
    const gain = context.createGain()
    const at = start + i * 0.16
    oscillator.frequency.value = frequency
    gain.gain.setValueAtTime(0.08, at)
    gain.gain.exponentialRampToValueAtTime(0.001, at + 0.15)
    oscillator.connect(gain).connect(context.destination)
    oscillator.start(at)
    oscillator.stop(at + 0.16)
  }
}
