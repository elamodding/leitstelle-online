let context: AudioContext | undefined

/** Browser erlauben Ton erst nach einer Eingabe des Nutzers. */
export function audio(): AudioContext {
  context ??= new AudioContext()
  if (context.state === 'suspended') void context.resume()
  return context
}

function play(tones: { frequency: number; at: number; length: number }[]) {
  const context = audio()
  for (const { frequency, at, length } of tones) {
    const oscillator = context.createOscillator()
    const gain = context.createGain()
    const start = context.currentTime + at
    oscillator.frequency.value = frequency
    gain.gain.setValueAtTime(0.08, start)
    gain.gain.exponentialRampToValueAtTime(0.001, start + length)
    oscillator.connect(gain).connect(context.destination)
    oscillator.start(start)
    oscillator.stop(start + length + 0.01)
  }
}

/** Kurzer Zweiton für neue Einsätze. */
export const playAlert = () => play([660, 880].map((frequency, i) => ({ frequency, at: i * 0.16, length: 0.15 })))

/** Einmal Klingeln: ein Triller aus schnell wechselnden Tönen. */
export const playRing = () =>
  play(Array.from({ length: 14 }, (_, i) => ({ frequency: i % 2 ? 1050 : 840, at: i * 0.07, length: 0.07 })))
