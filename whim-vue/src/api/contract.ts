/** 宿主与插件页面使用相同的接口响应格式。 */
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
