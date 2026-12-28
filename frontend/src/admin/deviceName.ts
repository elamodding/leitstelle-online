/** Lesbarer Name aus der Kennung des Browsers, zum Beispiel „Chrome auf Windows“. */
export function deviceName(agent: string): string {
  const browser = /Edg\//.test(agent) ? 'Edge' : /OPR\//.test(agent) ? 'Opera' : /Firefox\/|FxiOS/.test(agent) ? 'Firefox'
    : /Chrome\/|CriOS/.test(agent) ? 'Chrome' : /Safari\//.test(agent) ? 'Safari' : 'Browser'
  const system = /iPhone/.test(agent) ? 'iPhone' : /iPad/.test(agent) ? 'iPad' : /Android/.test(agent) ? 'Android' : /Windows/.test(agent) ? 'Windows'
    : /Mac OS X|Macintosh/.test(agent) ? 'Mac' : /Linux|X11/.test(agent) ? 'Linux' : ''
  return system ? `${browser} auf ${system}` : browser
}
