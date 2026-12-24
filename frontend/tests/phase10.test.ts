import { describe, expect, it } from 'vitest'
import { heapGb, regionLabel, REGIONS, serverAddress, serviceRows, taskReport } from '@/admin/server'
import type { ServerFacts, SystemOverview } from '@/admin/types'

const tasks = (status: SystemOverview['tasks']['status'], busy = false, waiting = false) => ({ available: true, busy, waiting, status })

describe('Server und KI', () => {
  it('reports the state of a server task in one sentence', () => {
    expect(taskReport(tasks(undefined))).toBe('')
    expect(taskReport(tasks({ task: 'update', state: 'DONE' }, true, true))).toBe('Ein Auftrag wartet auf seinen Start.')
    expect(taskReport(tasks({ task: 'update', state: 'RUNNING' }, true))).toBe('Update läuft …')
    expect(taskReport(tasks({ task: 'update', state: 'RUNNING' }))).toContain('abgebrochen')
    expect(taskReport(tasks({ task: 'setup', state: 'FAILED', message: 'Port 80 ist belegt' }))).toBe('Neueinrichtung des Servers fehlgeschlagen: Port 80 ist belegt')
  })

  it('names the address after the setup', () => {
    expect(serverAddress('spiel.example.de', 80, true)).toBe('https://spiel.example.de')
    expect(serverAddress('spiel.example.de', 80, false)).toBe('http://spiel.example.de')
    expect(serverAddress('spiel.example.de', 8090, false)).toBe('https://spiel.example.de')
    expect(serverAddress('', 8090, false)).toBe('http://<IP-Adresse>:8090')
  })

  it('reads heap sizes and regions from the configuration', () => {
    expect([heapGb('4g'), heapGb('1536m'), heapGb('')]).toEqual([4, 2, 1])
    expect(REGIONS).toHaveLength(17)
    expect(regionLabel('https://download.geofabrik.de/europe/germany/bayern-latest.osm.pbf')).toBe('Bayern')
    expect(regionLabel('https://example.org/x')).toBe('https://example.org/x')
  })

  it('translates service states', () => {
    const rows = serviceRows({ services: { nginx: 'failed', postgresql: 'active' } } as unknown as ServerFacts)
    expect(rows.map((r) => [r.label, r.state, r.good])).toEqual([['Webserver', 'gestört', false], ['Datenbank', 'läuft', true]])
  })
})
