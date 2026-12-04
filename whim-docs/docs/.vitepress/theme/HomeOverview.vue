<script setup lang="ts">
import { withBase } from 'vitepress'
import { guideSections } from '../catalog.mts'

const modules = [
  ['whim-vue', '管理界面', '页面、表单和前端请求'],
  ['whim-start', '应用入口', '启动服务、暴露 HTTP 接口'],
  ['whim-modules', '业务模块', '组织、用户与角色等业务规则'],
  ['whim-framework', '公共能力', '认证、持久化、缓存与推送']
]

const steps = [
  {
    title: '先跑通服务',
    description: '准备 MySQL 和 Redis，启动前后端容器。能打开登录页后，再验证后台请求。',
    link: guideSections[0].items[0].link,
    label: '查看部署步骤'
  },
  {
    title: '建立部门与成员',
    description: '先建部门，再给用户设置主部门。有了正常成员，就可以回到部门选择负责人。',
    link: guideSections[1].items[0].link + '#业务边界与事务',
    label: '查看组织规则'
  },
  {
    title: '用普通账号验证授权',
    description: '给用户分配角色，重新登录，核对可见菜单、可执行操作和能查到的数据。',
    link: guideSections[1].items[1].link + '#关系和授权约束',
    label: '查看授权约束'
  }
]
</script>

<template>
  <section id="overview" class="overview" aria-labelledby="about-whim">
    <div class="overview-copy">
      <h2 id="about-whim">认识 Whim</h2>
      <p class="lead">一个围绕组织、账号与权限搭建的管理后台。</p>
      <p>部门和岗位描述成员在哪里任职。角色决定可以执行哪些操作，以及这些操作能访问哪些数据。前端由 Vue 3 构建，后端通过 Spring Boot 组合业务模块与公共能力。</p>
    </div>
    <div class="project-map">
      <h3>项目结构</h3>
      <dl>
        <div v-for="[path, title, detail] in modules" :key="path" class="module">
          <dt><code>{{ path }}/</code></dt>
          <dd><strong>{{ title }}</strong><span>{{ detail }}</span></dd>
        </div>
      </dl>
    </div>
  </section>

  <section class="onboarding" aria-labelledby="first-setup">
    <div class="section-head">
      <h2 id="first-setup">第一次配置后台</h2>
      <p>从一套刚部署的服务，到一个可以验证权限的普通账号。</p>
    </div>
    <ol class="steps">
      <li v-for="(step, index) in steps" :key="step.title">
        <span class="step-index" aria-hidden="true">0{{ index + 1 }}</span>
        <h3>{{ step.title }}</h3>
        <p>{{ step.description }}</p>
        <a :href="withBase(step.link)">{{ step.label }} <span aria-hidden="true">→</span></a>
      </li>
    </ol>
  </section>
</template>

<style scoped>
.overview {
  display: grid;
  grid-template-columns: minmax(0, .88fr) minmax(0, 1.12fr);
  gap: clamp(24px, 4vw, 64px);
  align-items: start;
  scroll-margin-top: 20px;
}
.overview-copy, .onboarding { background: var(--sheet-bg); border-radius: 16px; padding: var(--sheet-padding); }
h2, h3, p, dl, dt, dd, ol { margin: 0; }
h2 { font-size: clamp(25px, 2.6vw, 38px); line-height: 1.35; font-weight: 650; letter-spacing: -.045em; }
.overview-copy .lead { margin-block: 20px 12px; font-size: clamp(18px, 1.65vw, 23px); line-height: 1.65; color: var(--whim-ink); }
.overview-copy p, .section-head p, .steps p { color: var(--whim-muted); font-size: 15px; line-height: 1.9; }
.project-map { margin-top: clamp(40px, 6vw, 90px); padding: clamp(22px, 2.6vw, 38px); background: rgb(20 45 61 / 92%); color: #f5f3e8; border-radius: 13px; }
.project-map h3 { padding-bottom: 16px; font-size: 17px; font-weight: 600; }
.module { display: grid; grid-template-columns: minmax(120px, .9fr) 1.1fr; gap: 12px; padding-block: 12px; border-top: 1px solid #3b505a; }
.module:last-child { padding-bottom: 0; }
.module dt { color: #edbc8c; font: 14px/1.6 Consolas, monospace; }
.module dd { display: grid; gap: 2px; font-size: 13px; line-height: 1.6; }
.module dd strong { font-weight: 600; }
.module dd span { color: #c0ced0; }
.section-head p { margin-top: 9px; }
.steps { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); margin-top: 32px; padding: 0; list-style: none; }
.steps li { display: flex; flex-direction: column; align-items: start; padding-inline: clamp(18px, 2.6vw, 40px); border-inline-start: 1px solid var(--whim-rule); }
.steps li:first-child { border: 0; padding-inline-start: 0; }
.steps li:last-child { padding-inline-end: 0; }
.step-index { color: var(--vp-c-brand-1); font: 15px/1.3 Consolas, monospace; }
.steps h3 { margin-block: 12px 8px; font-size: 20px; font-weight: 630; line-height: 1.5; }
.steps p { margin-bottom: 16px; font-size: 14px; }
.steps a { margin-top: auto; padding-block: 6px; color: var(--vp-c-brand-1); font-size: 14px; font-weight: 600; }
.steps a:hover { text-decoration: underline; }
.steps a span { margin-inline-start: 6px; }

@media (max-width: 780px) {
  .overview { grid-template-columns: 1fr; gap: 20px; }
  .project-map { margin-top: 0; }
  .steps { grid-template-columns: 1fr; gap: 20px; }
  .steps li, .steps li:first-child { position: relative; border: 0; padding-inline: 40px 0; }
  .step-index { position: absolute; inset: 4px auto auto 0; }
  .steps h3 { margin-block: 0 6px; }
  .steps p { margin-bottom: 4px; }
}
@media (max-width: 390px) {
  .module { grid-template-columns: minmax(0, 1fr) 1fr; gap: 8px; }
  .module dt { font-size: 12px; }
}
</style>
