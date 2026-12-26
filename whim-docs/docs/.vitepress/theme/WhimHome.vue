<script setup lang="ts">
import { withBase } from 'vitepress'
import { VPIcon } from 'vitepress/theme'
import { guides } from '../catalog.mts'
import HomeOverview from './HomeOverview.vue'
import workstation from './assets/whim-workstation.webp'

const questions = [
  {
    title: '部署时要单独准备 MySQL 和 Redis 吗？',
    answer: '需要。项目的 Compose 配置只启动前端和后端。请先准备好 MySQL 和 Redis，再在后端环境变量中填写连接信息。',
    guide: guides.deployment,
    section: '一、部署前准备'
  },
  {
    title: '分配岗位后，为什么仍然没有操作权限？',
    answer: '岗位只记录任职关系。请在用户管理中为账号分配角色，并确认角色已获得对应的操作权限，数据范围也覆盖目标记录。',
    guide: guides.users,
    section: '关系和授权约束'
  },
  {
    title: '为什么在插件市场找不到第三方插件？',
    answer: '市场只提供 Whim 官方插件。第三方插件由开发者直接交付 ZIP。管理员选择「本地安装」，阅读风险提示并确认愿意承担后果，安装包通过校验后即可安装。',
    guide: guides.plugins,
    section: '安装第三方插件'
  },
  {
    title: '重新打包前端需要更换加密公钥吗？',
    answer: '不需要。前端在首次发送加密请求前自动获取公钥。后端默认复用已保存的私钥，升级容器时请保留密钥目录。',
    guide: guides.encryption,
    section: '密钥管理'
  },
  {
    title: 'SSE 重连后会补发离线消息吗？',
    answer: '服务端不保存事件历史。客户端重新连接成功后，应调用业务查询接口获取最新状态，再继续处理实时事件。',
    guide: guides.events,
    section: '发布'
  }
]
</script>

<template>
  <main class="manual">
    <section class="intro" aria-labelledby="manual-title">
      <div class="copy">
        <h1 id="manual-title">
          Whim
          <span>
            文档
            <svg viewBox="0 0 176 18" aria-hidden="true">
              <path d="M3 13Q75 -4 170 7Q174 8 172 11Q168 13 158 12Q84 6 11 17Q0 18 3 13Z" />
            </svg>
          </span>
        </h1>
        <p>基于 Spring Boot 4 和 Vue 3 的管理后台，支持角色授权、请求加密和实时消息推送。</p>
        <div class="actions">
          <a class="action primary" :href="withBase(guides.deployment.link)">
            开始部署 <span class="vpi-arrow-right" aria-hidden="true" />
          </a>
          <a
            class="action source"
            href="https://github.com/jince-boy/whim"
            target="_blank"
            rel="noopener noreferrer"
            aria-label="在 GitHub 查看源码（新窗口打开）"
          >
            <VPIcon icon="simple-icons:github" aria-hidden="true" /> 查看源码
          </a>
        </div>
      </div>

      <div class="workstation" aria-hidden="true">
        <img :src="workstation" width="1536" height="1024" alt="" fetchpriority="high" />
        <svg class="sleep" viewBox="0 0 84 65" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round" stroke-linejoin="round">
          <path d="m58 51 11-3-8 12 12-3" />
          <path d="m32 30 16 2-17 14 16 2" />
          <path d="m4 10 20-6-14 25 21-6" />
        </svg>
        <svg class="spark" viewBox="0 0 56 54" fill="currentColor">
          <path d="M22 8Q23 28 43 30Q24 32 22 52Q19 33 1 30Q19 28 22 8ZM46 0Q47 10 56 11Q47 12 46 22Q45 12 36 11Q45 10 46 0Z" />
        </svg>
      </div>
    </section>

    <HomeOverview />

    <section id="questions" class="questions" aria-labelledby="questions-title">
      <h2 id="questions-title">常见问题</h2>
      <div>
        <details v-for="question in questions" :key="question.title">
          <summary>
            {{ question.title }}
            <span class="vpi-plus" aria-hidden="true" />
          </summary>
          <p>{{ question.answer }}</p>
          <a :href="withBase(question.guide.link) + '#' + question.section">
            {{ question.guide.text }} · {{ question.section }}
            <span class="vpi-arrow-right" aria-hidden="true" />
          </a>
        </details>
      </div>
    </section>

    <footer>
      <span>Whim Docs</span>
      <a href="#VPContent">回到顶部 <span class="vpi-arrow-up" aria-hidden="true" /></a>
    </footer>
  </main>
</template>

<style scoped>
.manual {
  width: min(var(--manual-width), 100% - 3rem);
  margin-inline: auto;
}

.intro {
  display: grid;
  align-items: center;
  gap: 2.25rem;
  padding-block: 3rem 2.25rem;
}

.copy {
  text-align: center;
}

h1 {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: .2em;
  font-size: clamp(2.8rem, 14vw, 4.5rem);
  font-weight: 790;
  letter-spacing: -.036em;
  line-height: 1.1;
}

h1 span {
  position: relative;
  font-size: .82em;
  color: var(--manual-green);
  letter-spacing: -.025em;
}

h1 svg {
  position: absolute;
  left: -4%;
  bottom: -.23em;
  width: 110%;
  fill: #85dfb0;
}

.copy p {
  max-width: 26em;
  margin: 1.75rem auto 0;
  font-size: 1rem;
  line-height: 1.85;
  color: var(--manual-muted);
  text-wrap: balance;
}

.actions,
.action {
  display: flex;
  justify-content: center;
  align-items: center;
}

.actions {
  gap: .875rem;
  margin-top: 1.75rem;
}

.action {
  gap: .625rem;
  padding-inline: clamp(.875rem, 4vw, 1.5rem);
  min-height: 3rem;
  border-radius: .75rem;
  font-weight: 600;
  font-size: .9375rem;
  transition: transform .18s, background-color .18s, border-color .18s;
}

.action span {
  font-size: 1.25rem;
}

.primary {
  color: var(--vp-c-bg);
  background: var(--manual-button);
  box-shadow: 0 3px 6px rgb(7 89 63 / 12%);
}

.source {
  background: var(--manual-panel);
  border: 1px solid var(--vp-c-divider);
  box-shadow: 0 2px 4px rgb(16 48 36 / 4%);
}

.primary:hover {
  background: var(--manual-hover);
}

.source:hover {
  border-color: var(--manual-green);
}

.action:hover {
  transform: translateY(-2px);
}

.action:active {
  transform: scale(.97);
}

.workstation {
  position: relative;
  width: min(90%, 21rem);
  margin: auto;
  isolation: isolate;
}

.workstation::before,
.workstation::after {
  content: '';
  position: absolute;
  z-index: -1;
}

.workstation::before {
  inset: -9% -7%;
  background:
    radial-gradient(circle, rgb(82 155 115 / 29%) 1px, transparent 1.2px) center / 18px 18px,
    radial-gradient(ellipse, rgb(137 229 179 / 34%), transparent 73%);
  mask-image: radial-gradient(ellipse, #000 25%, transparent 73%);
}

.workstation::after {
  inset: 61% 0 -6%;
  background: radial-gradient(ellipse, rgb(26 55 37 / 23%), transparent 69%);
}

.sleep,
.spark {
  position: absolute;
  width: 13%;
  top: 4%;
  left: 14%;
  color: var(--manual-green);
}

.spark {
  left: 82%;
  top: 15%;
  width: 8%;
  color: #f6a039;
}

.questions {
  display: grid;
  gap: 1rem;
  padding-block: clamp(2.5rem, 5vw, 4rem);
  scroll-margin-top: var(--vp-nav-height);
}

h2 {
  font-size: 1.5rem;
  line-height: 1.4;
  font-weight: 700;
}

details {
  border-bottom: 1px solid var(--manual-line);
}

summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding-block: 1.2rem;
  font-weight: 550;
  line-height: 1.6;
  cursor: pointer;
  list-style: none;
  text-wrap: balance;
}

summary::-webkit-details-marker {
  display: none;
}

.vpi-plus {
  flex: none;
  font-size: 1.125rem;
  color: var(--manual-muted);
  transition: transform .2s;
}

details[open] .vpi-plus {
  transform: rotate(45deg);
}

details p {
  color: var(--manual-muted);
  font-size: .9375rem;
  line-height: 1.85;
}

details a,
footer a {
  display: inline-flex;
  align-items: center;
  gap: .5rem;
  min-height: 2.75rem;
  font-size: .875rem;
}

details a,
summary:hover,
details[open] summary,
footer a:hover {
  color: var(--manual-green);
}

details a {
  margin-block: .25rem .75rem;
  font-weight: 550;
}

details a:hover {
  text-decoration: underline;
  text-underline-offset: .25em;
}

footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-block: 1rem 1.5rem;
  color: var(--manual-muted);
  font-weight: 600;
  font-size: .875rem;
}

.manual :deep(:focus-visible) {
  outline: 3px solid var(--manual-green);
  outline-offset: 4px;
}

@media (min-width: 48rem) {
  .manual {
    width: min(var(--manual-width), 100% - 4rem);
  }

  .intro {
    grid-template-columns: 1fr 1fr;
    padding-block: clamp(3.25rem, 5vw, 4.75rem);
    gap: 1rem;
  }

  .copy {
    text-align: left;
  }

  h1,
  .actions {
    justify-content: start;
  }

  h1 {
    font-size: clamp(3.75rem, 6.25vw, 5.75rem);
  }

  .copy p {
    margin: 2rem 0 0;
    font-size: clamp(1rem, 1.4vw, 1.1875rem);
  }

  .actions {
    margin-top: 2.125rem;
  }

  .action {
    font-size: 1rem;
  }

  .workstation {
    width: min(95%, 32rem);
  }

  .questions {
    grid-template-columns: 1fr 2.2fr;
    margin-top: clamp(3rem, 5vw, 4rem);
    padding-block: 2.75rem;
    border-top: 1px solid var(--manual-line);
  }

  h2 {
    padding-top: .875rem;
  }
}

@media (prefers-reduced-motion: no-preference) {
  .copy,
  .workstation {
    animation: enter .4s ease-out backwards;
  }

  .workstation {
    animation-delay: 80ms;
  }

  @keyframes enter {
    from { opacity: 0; transform: translateY(8px); }
  }
}

@media (prefers-reduced-motion: reduce) {
  .action,
  .vpi-plus {
    transition: none;
  }
}
</style>
