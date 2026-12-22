import axios, { AxiosError, type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { fetchEventSource } from '@microsoft/fetch-event-source'
import { saveAs } from 'file-saver'
import router from '@/router'
import { useAuthStore } from '@/stores/modules/auth.ts'
import { encryptRequest } from './requestEncryption'
import { message } from '@/plugins'
import { RequestMethod, type ApiResponse } from './contract'

export { RequestMethod, type ApiResponse } from './contract'

const axiosInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  timeout: 10000,
})

const SESSION_INVALID_MESSAGE = '登录信息已失效，请重新登录'
let redirectingToLogin = false

/** 读取普通响应或 JSON Blob 中的错误信息，保留原始响应数据。 */
const readResponseBody = async (
  response: AxiosResponse<unknown>,
): Promise<Partial<ApiResponse> | undefined> => {
  let data = response.data
  if (data instanceof Blob) {
    const contentType = String(response.headers['content-type'] || data.type)
    if (!/(\/|\+)json\b/i.test(contentType)) return
    try {
      data = JSON.parse(await data.text())
    } catch {
      return
    }
  }
  if (typeof data === 'object' && data !== null) {
    return data as Partial<ApiResponse>
  }
}

/** 清理失效登录状态并跳转，合并并发请求触发的登录跳转。 */
const handleUnauthorized = async (errorMessage: string, authorization: unknown) => {
  const authStore = useAuthStore()
  const activeAuthorization = authStore.isLogin
    ? `${authStore.tokenType} ${authStore.getToken}`
    : undefined
  // 旧账号请求的 401 不能清理后来建立的新会话。
  if (authorization !== activeAuthorization) return
  if (redirectingToLogin) return
  redirectingToLogin = true
  try {
    const currentRoute = router.currentRoute.value
    const redirect = window.location.pathname + window.location.search + window.location.hash
    authStore.logout()
    message.warning(errorMessage)
    if (currentRoute.path !== '/login') {
      await router.replace({
        path: '/login',
        query: { redirect: encodeURIComponent(redirect) },
      })
    }
  } finally {
    redirectingToLogin = false
  }
}

// 请求统一携带当前登录令牌，并自动加密 JSON 请求体。
axiosInstance.interceptors.request.use(
  async (config) => {
    const authStore = useAuthStore()
    const token = authStore.getToken
    if (token) {
      config.headers.set('Authorization', `${authStore.tokenType} ${token}`)
    }
    await encryptRequest(config, axiosInstance)
    return config
  },
  (error) => {
    return Promise.reject(error)
  },
)

// 拦截器保留完整响应，普通请求由 request 提取 data，下载读取响应头。
axiosInstance.interceptors.response.use(
  async (response: AxiosResponse<unknown>) => {
    const body = await readResponseBody(response)
    if (body?.code === 401) {
      const errorMessage = body.message || SESSION_INVALID_MESSAGE
      await handleUnauthorized(errorMessage, response.config.headers.get('Authorization'))
      throw new AxiosError(
        errorMessage,
        'ERR_UNAUTHORIZED',
        response.config,
        response.request,
        response,
      )
    }
    if (response.config.responseType === 'blob' && body?.code !== undefined && body.code !== 200) {
      const errorMessage = body.message || '文件下载失败，请稍后重试'
      message.error(errorMessage)
      throw new AxiosError(
        errorMessage,
        'ERR_BAD_RESPONSE',
        response.config,
        response.request,
        response,
      )
    }
    return response
  },
  async (error: unknown) => {
    if (!axios.isAxiosError(error) || axios.isCancel(error)) throw error
    if (error.code === 'ERR_REQUEST_ENCRYPTION') {
      message.error(error.message)
      throw error
    }
    const body = error.response ? await readResponseBody(error.response) : undefined
    const unauthorized = error.response?.status === 401 || body?.code === 401
    let errorMessage = '网络连接失败，请检查网络'
    if (unauthorized) {
      errorMessage = SESSION_INVALID_MESSAGE
    } else if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') {
      errorMessage = '请求超时，请稍后重试'
    } else if (error.response) {
      errorMessage = '请求失败，请稍后重试'
    }
    error.message = body?.message || errorMessage
    if (unauthorized) {
      await handleUnauthorized(error.message, error.config?.headers.get('Authorization'))
    } else {
      message.error(error.message)
    }
    throw error
  },
)

/** 通过认证请求头订阅系统事件，重连后由调用方重新同步业务状态。 */
export async function subscribeSystemEvents(
  signal: AbortSignal,
  onConnected: () => void,
  onEvent: (name: string) => void,
): Promise<void> {
  const auth = useAuthStore()
  if (!auth.getToken || signal.aborted) return
  const authorization = `${auth.tokenType} ${auth.getToken}`
  let delay = 1000
  let stop = false
  try {
    await fetchEventSource(
      `${import.meta.env.VITE_API_BASE_URL.replace(/\/$/, '')}/system/sse/subscribe`,
      {
        signal,
        // 后台标签也需要接收撤销事件，浏览器休眠或断网时由重连鉴权兜底。
        openWhenHidden: true,
        headers: { Authorization: authorization, Accept: 'text/event-stream, application/json' },
        async onopen(response) {
          if (
            response.ok &&
            response.headers.get('content-type')?.startsWith('text/event-stream')
          ) {
            delay = 1000
            onConnected()
            return
          }
          // 模块可由部署关闭；登录失效仍走公共请求层的账号切换保护。
          stop = [401, 403, 404].includes(response.status) || response.ok
          if (response.status === 401) {
            // 重连时的认证失败与普通请求共用后端提示，避免先收到的通用提示掩盖超时原因。
            const body: Partial<ApiResponse> | null = await response.json().catch(() => null)
            await handleUnauthorized(body?.message || SESSION_INVALID_MESSAGE, authorization)
          }
          throw new Error('实时连接未建立')
        },
        onmessage(event) {
          if (signal.aborted) return
          if (event.event === 'sessionInvalidated') {
            stop = true
            void handleUnauthorized(SESSION_INVALID_MESSAGE, authorization)
            return
          }
          if (event.event === 'plugin.changed' || event.event === 'plugin.message') {
            window.dispatchEvent(new CustomEvent(event.event, { detail: event.data }))
            return
          }
          if (event.event) onEvent(event.event)
        },
        onclose() {
          throw new Error('实时连接已结束')
        },
        onerror(error) {
          if (stop || signal.aborted) throw error
          const retry = delay
          delay = Math.min(delay * 2, 30000)
          return retry
        },
      },
    )
  } catch {
    // 无法订阅时，用户仍能通过打开铃铛和列表查询最新公告。
  }
}

/** 发送 JSON 接口请求并返回统一响应，其他业务状态码交由调用方处理。 */
export const request = async <T = unknown>(
  url: string,
  method: RequestMethod = RequestMethod.GET,
  config?: Omit<AxiosRequestConfig, 'url' | 'method' | 'responseType'>,
): Promise<ApiResponse<T>> => {
  const response = await axiosInstance.request<ApiResponse<T>>({
    ...config,
    url,
    method,
    responseType: 'json',
  })
  return response.data
}
/**
 * 下载文件
 * @param url 文件请求地址
 * @param fileName 保存的文件名
 * @param config 可选的 Axios 配置
 */
export const downloadFile = async (
  url: string,
  fileName?: string | null,
  config?: Omit<AxiosRequestConfig, 'url' | 'responseType'>,
): Promise<void> => {
  try {
    const response = await axiosInstance.request<Blob>({
      ...config,
      url,
      method: config?.method || RequestMethod.GET,
      responseType: 'blob',
    })
    if (!fileName) {
      const disposition = String(response.headers['content-disposition'] || '')
      if (disposition) {
        // 优先使用 filename* 的 UTF-8 编码，支持语言标记和引号。
        const extended = disposition.match(/(?:^|;)\s*filename\*\s*=\s*(?:"([^"]*)"|([^;]*))/i)
        const encoded = (extended?.[1] || extended?.[2])?.trim().match(/^UTF-8'[^']*'(.*)$/i)
        if (encoded) {
          try {
            fileName = decodeURIComponent(encoded[1])
          } catch {
            // 无效百分号编码时回退到普通 filename。
          }
        }
        if (!fileName) {
          const plain = disposition.match(
            /(?:^|;)\s*filename\s*=\s*(?:"((?:\\.|[^"\\])*)"|([^;]*))/i,
          )
          fileName = plain?.[1]?.replace(/\\(.)/g, '$1') || plain?.[2]?.trim()
        }
      }
    }
    // 文件名只保留末段，缺失时使用默认名称。
    fileName = fileName?.split(/[/\\]/).pop() || `download-${Date.now()}`
    saveAs(response.data, fileName)
  } catch (error) {
    console.error('文件下载失败', error)
    throw error
  }
}
export default axiosInstance
