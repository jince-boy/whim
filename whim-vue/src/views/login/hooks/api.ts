import { request, RequestMethod } from '@/api'
import type { CaptchaResult, LoginRequest, LoginResult, LoginChallenge, VerificationResult, VerifyLoginRequest } from './types'

/**
 * 登录
 * @param data 登录参数
 * @param signal 登录页离开时取消请求
 */
export const login = (data: LoginRequest, signal: AbortSignal) => {
  return request<LoginResult | LoginChallenge>('/system/auth/login', RequestMethod.POST, { data, signal })
}
/** 提交首次改密、验证器绑定、动态码或恢复码。 */
export const verifyLogin = (data: VerifyLoginRequest, signal: AbortSignal) => {
  return request<VerificationResult>('/system/auth/verifyLogin', RequestMethod.POST, { data, signal })
}
/**
 * 退出登录
 */
export const logout = () => {
  return request<void>('/system/auth/logout', RequestMethod.POST)
}
/**
 * 获取验证码
 */
export const fetchCaptcha = (signal?: AbortSignal) => {
  return request<CaptchaResult>('/system/auth/captcha', RequestMethod.GET, { signal })
}
