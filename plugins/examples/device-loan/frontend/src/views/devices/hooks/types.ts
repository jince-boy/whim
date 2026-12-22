export type Identifier = string | number

export interface Device {
  id: Identifier
  deptId: Identifier
  assetCode: string
  name: string
  borrowed: boolean
}

export interface DeviceForm {
  deptId: string | null
  assetCode: string
  name: string
}

export interface Department {
  id: string
  name: string
  children: Department[]
}
