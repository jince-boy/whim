export type BanStatus = 'ACTIVE' | 'RELEASED' | 'EXPIRED'
export interface SecurityBanCreate {
  address: string
  permanent: boolean
  durationMinutes: number | null
  reason: string
}
export interface SecurityBanRelease {
  id: string | number
  releaseReason: string
}
export interface SecurityBan extends Pick<SecurityBanCreate, 'address' | 'reason'> {
  id: string | number
  eventId: string | number | null
  expiresAt: string | null
  releasedAt: string | null
  releasedBy: string | number | null
  releaseReason: string | null
  createTime: string
  createBy: string | number | null
  status: BanStatus
}
export interface SecurityBanFilters {
  eventId: string
  address: string
  status: BanStatus | null
}
