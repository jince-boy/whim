import {
  computed,
  onBeforeUnmount,
  onMounted,
  reactive,
  ref,
  shallowRef,
  useTemplateRef,
  watch,
} from 'vue'
import { isAxiosError } from 'axios'
import type { CaptchaAnswer, CaptchaChallenge } from '@/components/behaviorCaptcha/hooks/types'
import type { FormInst } from 'naive-ui'
import type { LoginForm, LoginChallenge } from './types'
import { login, verifyLogin, fetchCaptcha } from './api'
import { useAuthStore } from '@/stores/modules/auth'
import { useRoute, useRouter } from 'vue-router'
import { message } from '@/plugins'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import {
  authenticatorCodePattern,
  getEnrollmentUri,
  recoveryCodePattern,
  validatePassword,
} from '@/utils/authentication'

const { createIcon } = useIcon()
const userIcon = createIcon('user')
const passwordIcon = createIcon('lock-keyhole')

/** 管理登录表单、验证码及登录后的跳转。 */
export function useLogin() {
  const authStore = useAuthStore()
  const router = useRouter()
  const route = useRoute()
  const formRef = useTemplateRef<FormInst>('formRef')
  const spinShow = ref(false)
  const form = reactive<LoginForm>({
    username: '',
    password: '',
    rememberMe: true,
  })
  const pageController = new AbortController()
  const puzzle = shallowRef<CaptchaChallenge>()
  let puzzleExpiresAt = 0
  const puzzleExpired = ref(false)
  watch(puzzle, (current, _, onCleanup) => {
    puzzleExpired.value = false
    if (!current) return
    // 仅标记过期，换图、关闭或离开页面时一起释放定时器。
    const timer = setTimeout(() => {
      puzzleExpired.value = true
    }, puzzleExpiresAt - Date.now())
    onCleanup(() => clearTimeout(timer))
  })

  // 登录步骤由一次服务端响应决定，切换时不保留上一份密钥或改密标记。
  const challenge = shallowRef<LoginChallenge>()
  const challengeId = computed(() => challenge.value?.challengeId)
  const changingPassword = computed(() => !!challenge.value?.passwordChangeRequired)
  const newPassword = ref('')
  const confirmPassword = ref('')
  const setup = computed(() => challenge.value?.setup)
  const savedRecovery = ref(false)
  const enrollmentUri = computed(() =>
    setup.value ? getEnrollmentUri(form.username, setup.value.secret) : '',
  )
  const passwordWarning = computed(() => {
    const validation = validatePassword(newPassword.value)
    if (validation !== true) return validation.message
    return newPassword.value === confirmPassword.value ? '' : '两次输入的密码不一致'
  })
  const secondCode = ref('')
  const recovering = ref(false)
  let challengeExpiresAt = 0
  let challengeTimer: ReturnType<typeof setTimeout> | undefined
  const validSecondCode = computed(() => {
    if (changingPassword.value) return !passwordWarning.value
    if (setup.value && !savedRecovery.value) return false
    return recovering.value
      ? recoveryCodePattern.test(secondCode.value)
      : authenticatorCodePattern.test(secondCode.value)
  })

  /** 离开挑战步骤后立即清除新密码、验证器密钥与恢复码。 */
  function clearChallenge() {
    clearTimeout(challengeTimer)
    challengeExpiresAt = 0
    challenge.value = undefined
    secondCode.value = ''
    recovering.value = false
    newPassword.value = ''
    confirmPassword.value = ''
    savedRecovery.value = false
  }

  /** 后台标签页可能延迟定时器，提交和重新可见时共用同一到期判断。 */
  function expireChallenge() {
    if (
      pageController.signal.aborted ||
      !challengeId.value ||
      spinShow.value ||
      Date.now() < challengeExpiresAt
    )
      return false
    clearChallenge()
    message.info('登录验证已过期，请重新登录')
    return true
  }

  /** 恢复码将解除旧绑定，显式切换模式避免误操作。 */
  function changeVerificationMode() {
    recovering.value = !recovering.value
    secondCode.value = ''
  }

  /** 登录前按需取图。仅后端明确关闭验证码时，当前登录才可以直接提交。 */
  async function loadPuzzle() {
    const requestedAt = Date.now()
    const result = await fetchCaptcha(pageController.signal)
    if (pageController.signal.aborted) return 'cancelled'
    if (result.code !== 200) {
      message.error(result.message)
      puzzle.value = undefined
      return 'cancelled'
    }
    if (result.data.enabled === false) {
      puzzle.value = undefined
      return 'disabled'
    }
    puzzleExpiresAt = requestedAt + result.data.puzzle.expiresIn * 1000
    puzzle.value = result.data.puzzle
    return 'ready'
  }

  /** 手动换图或作答失败时只获取新挑战，不能自动重发密码。 */
  async function refreshPuzzle() {
    if (spinShow.value || !puzzle.value) return
    spinShow.value = true
    try {
      await loadPuzzle()
    } catch {
      // 请求错误由公共拦截器提示，原图可能已经消费，返回登录表单。
      puzzle.value = undefined
    } finally {
      spinShow.value = false
    }
  }

  function closePuzzle(show: boolean) {
    if (!show && !spinShow.value) puzzle.value = undefined
  }

  /** 首次提交先校验表单，完成验证后把轨迹与账号密码一并加密提交。 */
  const handleLogin = async (answer?: CaptchaAnswer) => {
    if (spinShow.value || expireChallenge()) return
    if (answer?.id !== puzzle.value?.id) return
    const id = challengeId.value
    if (id ? !validSecondCode.value : !formRef.value) return
    if (answer && Date.now() >= puzzleExpiresAt) {
      message.info('验证已过期，请重新验证')
      await refreshPuzzle()
      return
    }
    spinShow.value = true
    let loginToken: string | undefined
    try {
      if (!id && !answer) {
        try {
          await formRef.value?.validate()
        } catch {
          return
        }
        if ((await loadPuzzle()) !== 'disabled') return
      }
      const requestedAt = Date.now()
      const signal = pageController.signal
      const res = id
        ? await verifyLogin(
            changingPassword.value
              ? { challengeId: id, newPassword: newPassword.value }
              : { challengeId: id, code: secondCode.value },
            signal,
          )
        : await login({ username: form.username, password: form.password, captcha: answer }, signal)
      if (signal.aborted) return
      puzzle.value = undefined
      if (res.code !== 200) {
        message.error(res.message)
        return
      }
      clearChallenge()
      form.password = ''
      if ('challengeId' in res.data) {
        challenge.value = res.data
        challengeExpiresAt = requestedAt + res.data.challengeExpiresIn * 1000
        challengeTimer = setTimeout(expireChallenge, challengeExpiresAt - Date.now())
        return
      }
      if (!('accessToken' in res.data)) {
        message.success(res.message)
        return
      }
      loginToken = res.data.accessToken
      authStore.login(res.data, form.rememberMe, form.username)
      let target = '/'
      const redirect = route.query.redirect
      if (typeof redirect === 'string') {
        try {
          const path = decodeURIComponent(redirect)
          if (path.startsWith('/') && !path.startsWith('//') && !path.startsWith('/login')) {
            target = path
          }
        } catch {
          // 无效跳转参数由导航守卫选择当前用户的默认入口。
        }
      }
      await router.replace(target)
      if (router.currentRoute.value.path === '/login') {
        if (authStore.getToken === loginToken) {
          authStore.logout()
          message.error('登录初始化未完成，请重新登录')
        }
        return
      }
      message.success(res.message)
    } catch (error) {
      if (pageController.signal.aborted && !loginToken) return
      // 路由加载失败也必须撤销本次登录，防止停在登录页却保留半完成的会话。
      if (loginToken && authStore.getToken === loginToken) {
        authStore.logout()
        message.error('登录后页面加载失败，请重试')
      }
      if (challengeId.value) secondCode.value = ''
      // 仅验证作答失败时换图。账号密码错误、封禁、限流等均回到登录表单。
      if (
        answer &&
        isAxiosError(error) &&
        error.response?.status === 400 &&
        !error.response.data?.data
      ) {
        spinShow.value = false
        await refreshPuzzle()
      } else {
        puzzle.value = undefined
      }
    } finally {
      spinShow.value = false
      expireChallenge()
    }
  }
  function handleVisibility() {
    if (document.visibilityState === 'visible') expireChallenge()
  }
  onMounted(() => document.addEventListener('visibilitychange', handleVisibility))
  onBeforeUnmount(() => {
    clearChallenge()
    form.password = ''
    pageController.abort()
    document.removeEventListener('visibilitychange', handleVisibility)
  })
  return {
    form,
    changingPassword,
    newPassword,
    confirmPassword,
    passwordWarning,
    setup,
    savedRecovery,
    enrollmentUri,
    challengeId,
    secondCode,
    recovering,
    validSecondCode,
    restartLogin: clearChallenge,
    changeVerificationMode,
    puzzle,
    puzzleExpired,
    closePuzzle,
    refreshPuzzle,
    userIcon,
    passwordIcon,
    handleLogin,
    spinShow,
  }
}
