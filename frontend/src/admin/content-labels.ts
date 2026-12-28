export { ORG_NAMES as ORG_LABEL } from '@/lib/orgs'

/** Fahrzeuge mit eigenem Muster für den Funkrufnamen statt dem ihrer Organisation. */
export const CALLSIGN_GROUPS = {
  seg: 'Ortsverband Rettungsdienst', air: 'Rettungshubschrauber', care: 'Krisenintervention', 'police-air': 'Polizeihubschrauber', 'highway-police': 'Autobahnpolizei', 'water-police': 'Wasserschutzpolizei',
  pioneers: 'Pioniere', 'military-police': 'Feldjäger', sar: 'SAR-Hubschrauber', 'federal-air': 'Bundespolizeihubschrauber',
} as const
