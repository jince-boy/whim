import type { AxiosRequestConfig } from 'axios'

export interface ApiResponse<T = unknown> {
  code: number
  message: string
  data: T
}

export enum RequestMethod {
  GET = 'GET',
  POST = 'POST',
  PUT = 'PUT',
  DELETE = 'DELETE',
  PATCH = 'PATCH',
}

export function request<T>(
  url: string,
  method?: RequestMethod,
  options?: Omit<AxiosRequestConfig, 'url' | 'method' | 'responseType'>,
): Promise<ApiResponse<T>>
