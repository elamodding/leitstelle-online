import { request } from '@/lib/api'
import type { Building, PersonKind, Rank, Transaction, Vehicle } from '@/lib/types'
import type {
  Account, AdminSession, AllianceDetail, AllianceRow, AuditEntry, BulkOverview, BulkRequest, Choices, ContentData,
  ContentItem, ContentKind, ContentVersion, DashboardData, DeployRequest, Deployment, MissionContent, MissionDetail,
  Named, Permission, PlayerDetail, PlayerRow, Position, Requirement, Role, Situation, Team,
} from './types'

const ROOT = '/api/v1/admin'
const get = <T>(path: string) => request<T>('GET', ROOT + path)
const post = <T = void>(path: string, body?: unknown) => request<T>('POST', ROOT + path, body)
const put = <T = void>(path: string, body: unknown) => request<T>('PUT', ROOT + path, body)
const remove = <T = void>(path: string) => request<T>('DELETE', ROOT + path)

/** Suchtext und Seitenzahl als Adressteil, leere Werte entfallen. */
export function query(values: Record<string, string | number | undefined>): string {
  const text = new URLSearchParams(Object.entries(values)
    .filter(([, v]) => v !== undefined && v !== '').map(([k, v]) => [k, String(v)])).toString()
  return text ? `?${text}` : ''
}

export interface AllianceProfile {
  name: string
  tag: string
  description: string
  rules: string
  notice: string
}

export const adminApi = {
  session: () => get<AdminSession>('/session'),
  setup: (password: string) => post<{ secret: string; uri: string }>('/session/setup', { password }),
  verify: (code: string) => post<AdminSession>('/session/verify', { code }),
  leave: () => remove('/session'),
  choices: () => get<Choices>('/choices'),
  targets: (q: string) => get<{ players: Named[]; alliances: Named[] }>(`/targets${query({ q })}`),
  dashboard: () => get<DashboardData>('/dashboard'),

  live: () => get<Situation>('/live'),
  deployments: () => get<Deployment[]>('/deployments'),
  deploy: (body: DeployRequest) => post<{ id: number; recipients: number }>('/deployments', body),
  cancelDeployment: (id: number) => remove(`/deployments/${id}`),
  mission: (id: number) => get<MissionDetail>(`/missions/${id}`),
  setRequirements: (id: number, requirements: Requirement[]) => put(`/missions/${id}/requirements`, { requirements }),
  escalate: (id: number, template: string) => post(`/missions/${id}/escalate`, { template }),
  addPersons: (id: number, body: { kind: PersonKind; count: number; department?: string; needsDoctor: boolean; needsTransport: boolean }) =>
    post(`/missions/${id}/persons`, body),
  finishMission: (id: number, reward: boolean) => post(`/missions/${id}/finish`, { reward }),
  deleteMission: (id: number) => remove(`/missions/${id}`),

  players: (q: string, page: number) => get<PlayerRow[]>(`/players${query({ q, page })}`),
  player: (id: number) => get<PlayerDetail>(`/players/${id}`),
  playerTransactions: (id: number, before: number) =>
    get<Transaction[]>(`/players/${id}/transactions${query({ before })}`),
  money: (id: number, body: { currency: 'CREDITS' | 'PREMIUM'; mode: 'ADD' | 'SUBTRACT' | 'SET'; amount: number; reason: string }) =>
    post<Account>(`/players/${id}/money`, body),
  saveAccount: (id: number, body: Pick<Account, 'bannedUntil' | 'banReason' | 'mutedUntil' | 'premiumUntil' | 'notes'>) =>
    put<Account>(`/players/${id}/account`, body),
  saveLogin: (id: number, name: string, email: string) => put<Account>(`/players/${id}/login`, { name, email }),
  newPassword: (id: number) => post<{ password: string }>(`/players/${id}/password`),
  message: (id: number, title: string, text: string) => post(`/players/${id}/messages`, { title, text }),
  deletePlayer: (id: number) => remove(`/players/${id}`),
  setRole: (id: number, role: Role) => put(`/players/${id}/role`, { role }),
  resetSecondFactor: (id: number) => remove(`/players/${id}/second-factor`),

  addBuilding: (body: { userId?: number; allianceId?: number; type: string; name: string } & Position) =>
    post<Building>('/buildings', body),
  saveBuilding: (id: number, body: { name: string; level: number; extensions: string[] }) =>
    put<Building>(`/buildings/${id}`, body),
  moveBuilding: (id: number, position: Position) => put<Building>(`/buildings/${id}/position`, position),
  deleteBuilding: (id: number) => remove(`/buildings/${id}`),
  addVehicle: (buildingId: number, type: string) => post<Vehicle>('/vehicles', { buildingId, type }),
  renameVehicle: (id: number, callsign: string) => put<Vehicle>(`/vehicles/${id}/callsign`, { callsign }),
  relocateVehicle: (id: number, buildingId: number) => put<Vehicle>(`/vehicles/${id}/station`, { buildingId }),
  recallVehicle: (id: number) => post(`/vehicles/${id}/recall`),
  resetVehicle: (id: number) => post(`/vehicles/${id}/reset`),
  deleteVehicle: (id: number) => remove(`/vehicles/${id}`),
  addPersonnel: (buildingId: number, count: number, trainings: string[]) =>
    post('/personnel', { buildingId, count, trainings }),
  teach: (id: number, training: string, ids?: number[]) =>
    post<{ count: number }>(`/players/${id}/trainings`, { training, ids }),
  finishCourses: (id: number) => post<{ count: number }>(`/players/${id}/courses/finish`),

  alliances: (q: string, page: number) => get<AllianceRow[]>(`/alliances${query({ q, page })}`),
  alliance: (id: number) => get<AllianceDetail>(`/alliances/${id}`),
  createAlliance: (body: { name: string; tag: string; description: string; leaderId: number }) =>
    post<{ id: number }>('/alliances', body),
  saveAlliance: (id: number, body: AllianceProfile) => put(`/alliances/${id}`, body),
  addMember: (id: number, userId: number) => post(`/alliances/${id}/members`, { userId }),
  setRank: (userId: number, rank: Rank) => put(`/players/${userId}/rank`, { rank }),
  removeMember: (userId: number) => remove(`/players/${userId}/alliance`),
  bookTreasury: (id: number, amount: number, set: boolean, reason: string) =>
    post(`/alliances/${id}/treasury`, { amount, set, reason }),
  setTax: (id: number, percent: number) => put(`/alliances/${id}/tax`, { percent }),
  dissolveAlliance: (id: number) => remove(`/alliances/${id}`),
  mergeAlliance: (id: number, sourceId: number) => post(`/alliances/${id}/merge`, { sourceId }),

  bulk: () => get<BulkOverview[]>('/bulk'),
  bulkCount: (allianceId?: number) => get<{ count: number }>(`/bulk/count${query({ allianceId })}`),
  startBulk: (body: BulkRequest) => post<{ id: number }>('/bulk', body),

  content: (kind: ContentKind) => get<ContentItem[]>(`/content/${kind}`),
  exportContent: (kind: ContentKind) => get<ContentData[]>(`/content/${kind}/export`),
  contentVersions: (kind: ContentKind, key: string) => get<ContentVersion[]>(`/content/${kind}/${key}/versions`),
  saveContent: (kind: ContentKind, data: ContentData, active: boolean) =>
    put(`/content/${kind}/${data.key}`, { data, active }),
  importContent: (kind: ContentKind, items: ContentData[]) =>
    post<{ count: number }>(`/content/${kind}/import`, { items }),
  bulkContent: (kind: ContentKind, body: { keys: string[]; creditsPercent?: number; active?: boolean }) =>
    post<{ count: number }>(`/content/${kind}/bulk`, body),
  testMission: (data: MissionContent, position?: Position) =>
    post('/content/mission-templates/test', { data, position }),
  deleteContent: (kind: ContentKind, key: string) => remove(`/content/${kind}/${key}`),

  team: () => get<Team>('/team'),
  savePermissions: (role: Role, permissions: Permission[]) => put(`/team/roles/${role}`, { permissions }),
  audit: (filter: { q?: string; type?: string; target?: string; before?: number }) =>
    get<AuditEntry[]>(`/audit${query(filter)}`),
}
