import type { TwoFactorSetup } from '@/views/profile/hooks/types'
import type { CaptchaAnswer, CaptchaChallenge } from '@/components/behaviorCaptcha/hooks/types'

export interface LoginRequest {
  username: string
  password: string
  captcha?: CaptchaAnswer
}

export interface LoginForm extends Pick<LoginRequest, 'username' | 'password'> {
  rememberMe: boolean
}

export interface LoginResult {
  tokenType: string
  accessToken: string
  expiresIn: number
}

export type CaptchaResult =
  | {
      enabled: false
      puzzle?: null
    }
  | {
      enabled: true
      puzzle: CaptchaChallenge
    }

/** 待完成的步骤由服务端签发的挑战决定。 */
export interface LoginChallenge {
  challengeId: string
  challengeExpiresIn: number
  passwordChangeRequired?: true
  setup?: TwoFactorSetup
}

export type VerifyLoginRequest = { challengeId: string } & (
  { code: string } | { newPassword: string }
)

/** 改密、找回和绑定完成后均需重新登录，这三种结果不含访问令牌。 */
export type VerificationResult =
  | LoginResult
  | LoginChallenge
  | { recovered: true }
  | { passwordChanged: true }
  | { enrolled: true }
