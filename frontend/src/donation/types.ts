/** Gegenstück: die Java-Records im Paket `donations`. */
export interface Way { title: string; text: string; url: string }
export interface Goal { title: string; target: number; received: number; asOf?: string }
export interface DonationPage { text: string; operator: string; receipts: boolean; imprint: string; privacy: string; ways: Way[]; goal?: Goal | null }
export interface Info { open: boolean; game?: string; forum?: string; page?: DonationPage }
