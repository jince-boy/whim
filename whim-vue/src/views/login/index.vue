<script setup lang="ts">
import { useLogin } from '@/views/login/hooks/useLogin.ts'
import { loginRules } from '@/views/login/hooks/rule.ts'
import systemSetting from '@/config/SystemSetting.ts'
import BehaviorCaptcha from '@/components/behaviorCaptcha/BehaviorCaptcha.vue'
import SiteLogo from '@/components/siteLogo/SiteLogo.vue'
import { useThemeVars } from 'naive-ui'
import { useThemeStore } from '@/stores/modules/theme'

defineOptions({
  name: 'LoginPage',
})

const themeVars = useThemeVars()
const themeStore = useThemeStore()
const {
  form,
  changingPassword, newPassword, confirmPassword, passwordWarning,
  setup, savedRecovery, enrollmentUri,
  challengeId, secondCode, recovering, validSecondCode, restartLogin, changeVerificationMode,
  puzzle, puzzleExpired, closePuzzle, refreshPuzzle,
  userIcon,
  passwordIcon,
  handleLogin,
  spinShow,
} = useLogin()
</script>

<template>
  <n-config-provider preflight-style-disabled>
    <div class="login-container">
      <header class="login-header">
        <div class="login-brand">
          <SiteLogo />
          <span>{{ systemSetting.title }}</span>
        </div>
        <span class="login-header-caption">工作，从这里开始</span>
      </header>
      <main class="login-main">
        <section class="login-intro" aria-labelledby="login-intro-title">
          <p class="login-eyebrow"><span aria-hidden="true"></span> 简单一点，专注更多</p>
          <h1 id="login-intro-title">让工作有序，<br /><span>让灵感发生。</span></h1>
          <p class="login-description">{{ systemSetting.description }}</p>
          <p class="login-note">留一点从容，给每一个新的开始。</p>
        </section>
        <div class="login-panel">
          <n-card class="login-box">
            <h2>{{ systemSetting.title }}</h2>
            <n-form v-if="changingPassword" :disabled="spinShow" @submit.prevent="handleLogin()">
              <n-p>首次登录，请先设置新密码。保存后临时密码立即失效。</n-p>
              <n-form-item label="新密码">
                <n-input v-model:value="newPassword" type="password" show-password-on="mousedown" :maxlength="72"
                  :input-props="{ autocomplete: 'new-password' }" />
              </n-form-item>
              <n-form-item label="确认新密码" :feedback="passwordWarning">
                <n-input v-model:value="confirmPassword" type="password" :maxlength="72"
                  :input-props="{ autocomplete: 'new-password' }" />
              </n-form-item>
              <n-button block type="primary" attr-type="submit" :disabled="!validSecondCode" :loading="spinShow">设置密码</n-button>
              <n-button text class="verification-actions" :disabled="spinShow" @click="restartLogin">返回密码登录</n-button>
            </n-form>
            <n-form v-else-if="challengeId" :disabled="spinShow" @submit.prevent="handleLogin()">
              <div v-if="setup" class="required-enrollment">
                <n-p>超级管理员须先绑定验证器。请使用手机验证器扫码或输入下方密钥。</n-p>
                <n-qr-code :value="enrollmentUri" :size="125" :padding="10" />
                <code>{{ setup.secret }}</code>
                <n-p>请单独保存一次性恢复码，手机丢失时可用于找回账号。</n-p>
                <code>{{ setup.recoveryCode }}</code>
                <n-checkbox v-model:checked="savedRecovery">我已保存恢复码</n-checkbox>
              </div>
              <n-form-item :label="recovering ? '一次性恢复码' : '验证器动态码'">
                <n-input v-model:value="secondCode" :key="recovering ? 'recovery' : 'otp'" autofocus
                  :maxlength="recovering ? 32 : 6" :placeholder="recovering ? '输入绑定时保存的32位恢复码' : '输入手机验证器中的6位数字'"
                  :input-props="{ autocomplete: 'one-time-code', inputmode: recovering ? 'text' : 'numeric' }" />
              </n-form-item>
              <n-p v-if="recovering">使用恢复码可解除旧验证器并退出所有设备。如果恢复码也已遗失，请联系超级管理员重置两步验证。</n-p>
              <n-button block attr-type="submit" :type="recovering ? 'warning' : 'primary'" :disabled="!validSecondCode" :loading="spinShow">
                {{ setup ? '确认绑定' : recovering ? '使用恢复码解除绑定' : '验证并登录' }}
              </n-button>
              <n-space justify="space-between" class="verification-actions">
                <n-button text :disabled="spinShow" @click="restartLogin">返回密码登录</n-button>
                <n-button v-if="!setup" text :disabled="spinShow" @click="changeVerificationMode">{{ recovering ? '使用动态码' : '手机丢失？' }}</n-button>
              </n-space>
            </n-form>
            <n-form v-else ref="formRef" :label-width="80" :model="form" :rules="loginRules" size="medium" :show-label="false" :disabled="spinShow" @submit.prevent="handleLogin()">
              <n-form-item path="username">
                <n-input v-model:value="form.username" placeholder="用户名" :maxlength="32" :input-props="{ autocomplete: 'username', 'aria-label': '用户名' }">
                  <template #prefix>
                    <n-icon :component="userIcon" />
                  </template>
                </n-input>
              </n-form-item>
              <n-form-item path="password">
                <n-input type="password" v-model:value="form.password" placeholder="密码" show-password-on="mousedown" :maxlength="72" :input-props="{ autocomplete: 'current-password', 'aria-label': '密码' }">
                  <template #prefix>
                    <n-icon :component="passwordIcon" />
                  </template>
                </n-input>
              </n-form-item>
              <n-form-item>
                <n-checkbox v-model:checked="form.rememberMe">保持登录</n-checkbox>
              </n-form-item>
              <n-form-item :show-feedback="false">
                <n-button block type="primary" attr-type="submit" :loading="spinShow">登录</n-button>
              </n-form-item>
            </n-form>
          </n-card>
          <p class="login-panel-note"><span aria-hidden="true"></span> 欢迎回来，开启今天的工作</p>
        </div>
      </main>
      <footer class="login-footer">
        <span class="copyright">{{ systemSetting.copyright }}</span>
      </footer>
      <n-modal
        :show="!!puzzle"
        preset="card"
        title="安全验证"
        style="width: min(388px, 94vw)"
        :closable="!spinShow"
        :mask-closable="!spinShow"
        :close-on-esc="!spinShow"
        @update:show="closePuzzle"
      >
        <BehaviorCaptcha
          v-if="puzzle"
          :key="puzzle.id"
          :puzzle="puzzle"
          :busy="spinShow"
          :expired="puzzleExpired"
          @refresh="refreshPuzzle"
          @submit="handleLogin"
        />
      </n-modal>
    </div>
  </n-config-provider>
</template>

<style scoped lang="scss">
.login-container {
  // 主色、背景和文字均读取全局主题，自动适配自定义颜色与深浅模式。
  --login-primary: v-bind('themeVars.primaryColor');
  --login-background: v-bind('themeVars.bodyColor');
  --login-surface: v-bind('themeVars.cardColor');
  --login-border: v-bind('themeVars.borderColor');
  --login-text: v-bind('themeVars.textColor1');
  --login-text-muted: v-bind('themeVars.textColor2');
  --login-shadow: color-mix(in srgb, var(--login-primary) 40%, #263238);
  color-scheme: v-bind('themeStore.getTheme.name');
  position: relative;
  isolation: isolate;
  display: grid;
  grid-template-rows: auto 1fr auto;
  box-sizing: border-box;
  min-height: 100vh;
  overflow: clip;
  padding: 32px clamp(24px, 5vw, 88px) 24px;
  color: var(--login-text);
  background:
    radial-gradient(
      ellipse at 6% 85%,
      color-mix(in srgb, var(--login-primary) 12%, var(--login-background)) 0,
      transparent 48%
    ),
    radial-gradient(
      ellipse at 94% 12%,
      color-mix(in srgb, var(--login-primary) 8%, var(--login-background)) 0,
      transparent 42%
    ),
    var(--login-background);
  line-height: 1.5;

  &::before {
    position: absolute;
    z-index: -1;
    inset: 0;
    background-image:
      linear-gradient(color-mix(in srgb, var(--login-primary) 6%, transparent) 1px, transparent 1px),
      linear-gradient(
        90deg,
        color-mix(in srgb, var(--login-primary) 6%, transparent) 1px,
        transparent 1px
      );
    background-size: 64px 64px;
    mask-image: linear-gradient(135deg, #0009, transparent 65%);
    content: '';
  }

  &::after {
    position: absolute;
    z-index: -1;
    top: -330px;
    right: -200px;
    width: 760px;
    height: 760px;
    border: 1px solid color-mix(in srgb, var(--login-primary) 14%, transparent);
    border-radius: 50%;
    box-shadow:
      0 0 0 72px color-mix(in srgb, var(--login-primary) 3%, transparent),
      0 0 0 144px color-mix(in srgb, var(--login-primary) 2%, transparent);
    content: '';
  }
}

.login-header,
.login-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
}

.login-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 21px;
  font-weight: 650;
  letter-spacing: -0.5px;

  img {
    width: 36px;
    height: 36px;
  }
}

.login-header-caption,
.login-footer {
  color: var(--login-text-muted);
  font-size: 12px;
}

.login-header-caption {
  letter-spacing: 2px;
}

.login-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 400px;
  align-items: center;
  gap: clamp(48px, 7vw, 112px);
  width: 100%;
  max-width: 1080px;
  margin: 0 auto;
  padding: 64px 0;
}

.login-intro {
  min-width: 0;

  h1 {
    margin: 24px 0 20px;
    font-size: clamp(38px, 3.8vw, 56px);
    font-weight: 600;
    line-height: 1.4;
    letter-spacing: -2px;

    span {
      display: inline-block;
      color: var(--login-primary);
    }
  }
}

.login-eyebrow {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0;
  color: var(--login-text-muted);
  font-size: 12px;
  letter-spacing: 3px;

  span {
    width: 24px;
    height: 1px;
    background: var(--login-primary);
  }
}

.login-description {
  margin: 0;
  color: var(--login-text-muted);
  font-size: 15px;
  line-height: 1.8;
}

.login-note {
  margin: 32px 0 0;
  color: var(--login-text-muted);
  font-size: 12px;
  letter-spacing: 1px;
}

.login-panel {
  position: relative;
  width: 100%;

  &::before {
    position: absolute;
    z-index: -1;
    inset: -12px 12px 42px -12px;
    border: 1px solid color-mix(in srgb, var(--login-primary) 18%, transparent);
    border-radius: 24px;
    transform: rotate(-3deg);
    background: color-mix(in srgb, var(--login-surface) 22%, transparent);
    content: '';
  }
}

.login-panel-note {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin: 24px 0 0;
  color: var(--login-text-muted);
  font-size: 12px;
  letter-spacing: 1px;

  span {
    width: 5px;
    height: 5px;
    border-radius: 50%;
    background: var(--login-primary);
  }
}

.login-box {
  max-width: 400px;
  min-height: 348px;
  border: 1px solid var(--login-border);
  border-radius: 20px;
  background: color-mix(in srgb, var(--login-surface) 93%, transparent);
  box-shadow:
    0 24px 64px -24px color-mix(in srgb, var(--login-shadow) 19%, transparent),
    0 4px 16px color-mix(in srgb, var(--login-shadow) 2%, transparent);

  :deep(.n-card-content) {
    display: flex;
    flex-direction: column;
    justify-content: center;
  }

  :deep(.n-input__placeholder) {
    line-height: 1.6;
  }

  h2 {
    margin: 0 0 20px;
    text-align: center;
  }

  .required-enrollment {
    display: grid;
    justify-items: center;
    gap: 10px;
    margin-bottom: 16px;

    p { margin: 0; }
    code { overflow-wrap: anywhere; user-select: all; }
  }
}

.verification-actions {
  margin-top: 16px;
}

.login-footer {
  justify-content: flex-end;
}

.copyright {
  text-align: right;
  overflow-wrap: anywhere;
}

@media (min-width: 901px) and (max-height: 800px) {
  .login-main {
    padding: 36px 0;
  }
}

@media (max-width: 900px) {
  .login-container {
    padding: 28px 24px 20px;
  }

  .login-main {
    grid-template-columns: minmax(0, 400px);
    justify-content: center;
    gap: 36px;
    padding: 48px 0;
  }

  .login-intro {
    text-align: center;

    h1 {
      margin: 14px 0 12px;
      font-size: 32px;
      letter-spacing: -1px;

      br {
        display: none;
      }
    }
  }

  .login-eyebrow {
    justify-content: center;
    font-size: 11px;
    letter-spacing: 2px;
  }

  .login-note {
    display: none;
  }

  .login-description {
    font-size: 13px;
  }

  .login-footer {
    justify-content: center;
  }

  .copyright {
    text-align: center;
    font-size: 11px;
  }
}

@media (max-width: 480px) {
  .login-container {
    padding: 20px 20px 16px;
  }

  .login-header-caption {
    display: none;
  }

  .login-brand {
    gap: 8px;
    font-size: 18px;

    img {
      width: 30px;
      height: 30px;
    }
  }

  .login-main {
    gap: 28px;
    padding: 32px 0;
  }

  .login-intro h1 {
    font-size: 26px;
  }

  .login-panel-note {
    margin-top: 18px;
    font-size: 11px;
  }
}
</style>
