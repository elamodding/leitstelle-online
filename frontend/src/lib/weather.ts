import type { WeatherKind, WeatherNow } from './types'

export const WEATHER_LABEL: Record<WeatherKind, string> = {
  CLEAR: 'Klar', CLOUDY: 'Bewölkt', RAIN: 'Regen', STORM: 'Sturm', THUNDER: 'Gewitter', SNOW: 'Schnee', ICE: 'Glatteis', FOG: 'Nebel', HEAT: 'Hitze',
}

/** Was das Wetter an den Fahrzeiten ändert, leer ohne Auswirkung. */
export function weatherEffect(weather: WeatherNow): string {
  const slower = (factor: number) => Math.round((1 - factor) * 100)
  return [
    slower(weather.road) > 0 && `Fahrzeuge fahren ${slower(weather.road)} % langsamer`,
    slower(weather.air) > 0 && `Hubschrauber fliegen ${slower(weather.air)} % langsamer`,
  ].filter(Boolean).join(', ')
}
