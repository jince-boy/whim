import { defineStore } from 'pinia'
import { usePermissionStore } from '@/stores/modules/permission'
import { useUserStore } from '@/stores/modules/user'
import { useTabStore } from '@/stores/modules/tab'
import { useKeepAliveStore } from '@/stores/modules/keepAlive'
import { useDictStore } from '@/stores/modules/dict'
import type { LoginResult } from '@/views/login/hooks/types'

/** 只从完整的令牌对象恢复会话，损坏或过期格式的缓存按未登录处理。 */
function readSession(storage: Storage) {
  const raw = storage.getItem('token')
  if (!raw) return
  try {
    const saved: unknown = JSON.parse(raw)
    if (
      typeof saved === 'object' &&
      saved !== null &&
      'token' in saved &&
      typeof saved.token === 'string' &&
      saved.token &&
      'tokenType' in saved &&
      typeof saved.tokenType === 'string' &&
      saved.tokenType
    ) {
      return {
        token: saved.token,
        tokenType: saved.tokenType,
        username: storage.getItem('username') || '',
      }
    }
  } catch {
    // 缓存不可解析时仍允许进入登录页。
  }
  clearSession(storage)
}

function clearSession(storage: Storage) {
  storage.removeItem('token')
  storage.removeItem('username')
}

/** 会话切换时清除上一账号的授权、导航和页面实例。 */
function resetAccount() {
  usePermissionStore().resetRouter()
  useUserStore().clearUserInfo()
  useDictStore().clearDictionaries()
  useTabStore().clearTabs()
  useKeepAliveStore().clearKeepAlive()
}

export const useAuthStore = defineStore('auth', {
  state: () =>
    readSession(localStorage) ??
    readSession(sessionStorage) ?? {
      token: null,
      tokenType: 'Bearer',
      username: '',
    },
  getters: {
    getToken: (state) => state.token,
    isLogin: (state) => {
      return !!state.token
    },
  },
  actions: {
    /** 保存后端令牌和账号；保持登录时持久化，否则仅保存于当前会话。 */
    login(result: LoginResult, rememberMe: boolean, username: string) {
      resetAccount()
      this.token = result.accessToken
      this.tokenType = result.tokenType
      this.username = username
      const storage = rememberMe ? localStorage : sessionStorage
      clearSession(rememberMe ? sessionStorage : localStorage)
      storage.setItem('token', JSON.stringify({ token: this.token, tokenType: this.tokenType }))
      storage.setItem('username', username)
    },
    /** 清理登录令牌、用户授权、动态路由、标签页和页面缓存名单。 */
    logout() {
      const token = this.token
      this.token = null
      this.tokenType = 'Bearer'
      this.username = ''
      for (const storage of [localStorage, sessionStorage]) {
        // 后台旧标签页收到失效通知时，其他标签页可能已经把新会话写入共享存储。
        const saved = readSession(storage)
        if (!saved || saved.token === token) clearSession(storage)
      }
      resetAccount()
    },
  },
})
