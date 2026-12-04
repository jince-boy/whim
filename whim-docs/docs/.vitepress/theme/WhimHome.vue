<script setup lang="ts">
import { withBase } from 'vitepress'
import { guideSections } from '../catalog.mts'
import HomeOverview from './HomeOverview.vue'
import SunsetLandscape from './SunsetLandscape.vue'

const articleCount = guideSections.reduce((total, section) => total + section.items.length, 0)
</script>

<template>
  <main id="home" class="field-guide">
    <SunsetLandscape />
    <section class="hero-intro" aria-labelledby="cover-title">
      <div class="cover-copy">
        <p class="stack"><span aria-hidden="true"></span>Spring Boot 4.1 <i>/</i> Vue 3</p>
        <h1 id="cover-title"><span lang="en">Whim</span> 文档</h1>
        <p class="intro">从部署第一套 Whim 开始，了解组织与权限，<br class="wide-break" />为你的应用接入加密请求与实时推送。</p>
        <div class="actions">
          <a class="action primary" :href="withBase(guideSections[0].items[0].link)">阅读部署指南 <span aria-hidden="true">→</span></a>
          <a class="action secondary" href="#directory">浏览目录 <span aria-hidden="true">↓</span></a>
        </div>
      </div>
      <a class="explore" href="#overview"><span aria-hidden="true">↓</span> 探索项目</a>
    </section>

    <div class="home-body">
      <HomeOverview />
      <section id="directory" class="directory" aria-labelledby="directory-title">
        <div class="directory-heading">
          <h2 id="directory-title">文档目录</h2>
          <span class="heading-rule" aria-hidden="true"></span>
          <span class="count">共 {{ articleCount }} 篇</span>
        </div>
        <div class="sections">
          <article v-for="section in guideSections" :key="section.id" class="guide-card" :class="section.id">
            <div class="card-heading">
              <span class="icon-tile" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">
                  <g v-if="section.id === 'deploy'">
                    <path d="M12 3 21 8 12 13 3 8Z M3 12l9 5 9-5 M3 16l9 5 9-5" />
                  </g>
                  <g v-else-if="section.id === 'manage'">
                    <rect x="9" y="3" width="6" height="5" rx="1" />
                    <path d="M12 8v4M5 16v-4h14v4" />
                    <rect x="2" y="16" width="6" height="5" rx="1" />
                    <rect x="16" y="16" width="6" height="5" rx="1" />
                  </g>
                  <path v-else d="m7.5 7-5 5 5 5m9-10 5 5-5 5m-3-13-3 16" />
                </svg>
              </span>
              <h3>{{ section.text }}</h3>
            </div>
            <p>{{ section.description }}</p>
            <ul>
              <li v-for="item in section.items" :key="item.link">
                <a :href="withBase(item.link)">{{ item.text }} <span aria-hidden="true">→</span></a>
              </li>
            </ul>
          </article>
        </div>
      </section>
      <footer class="home-footer"><span>Whim Docs</span><a href="#home">返回顶部 ↑</a></footer>
    </div>
  </main>
</template>

<style scoped>
.field-guide {
  position: relative;
  isolation: isolate;
  width: 100%;
  --sheet-bg: color-mix(in srgb, var(--whim-paper) 94%, transparent);
  --sheet-padding: clamp(24px, 3.2vw, 46px);
}
.hero-intro {
  position: relative;
  display: grid;
  align-content: center;
  min-height: 100vh;
  min-height: 100svh;
  padding: 4rem max(6vw, calc((100% - 1200px) / 2));
  color: #fff9ec;
}
.stack, .intro, .hero-intro h1, .directory h2, .guide-card h3, .guide-card p { margin: 0; }
.stack {
  display: flex; align-items: center; gap: 12px;
  font: 500 13px/1.5 Consolas, monospace; letter-spacing: .04em; color: #e6eaeb;
}
.stack span { width: 32px; height: 2px; background: #efa46d; }
.stack i { font-style: normal; color: #b0bdc5; }
.hero-intro h1 {
  display: flex; align-items: baseline; gap: .25em;
  margin-block: 23px 22px;
  font-size: clamp(50px, 5vw, 80px); font-weight: 640; line-height: 1; letter-spacing: -.045em;
}
.hero-intro h1 span { font: 400 1.38em/.94 Georgia, "Times New Roman", serif; letter-spacing: -.065em; }
.intro { color: #ebefed; font-size: clamp(16px, 1.25vw, 19px); line-height: 1.85; }
.actions { display: flex; flex-wrap: wrap; gap: 12px; margin-top: 29px; }
.action {
  display: inline-flex; align-items: center; gap: 15px; min-height: 44px; padding-inline: 18px;
  border: 1px solid transparent; border-radius: 7px; font-size: 14px; font-weight: 600;
}
.action span { font: 400 18px/1 Arial, sans-serif; }
.primary { background: #faf4e8; color: #152d3e; }
.primary:hover { background: #ffe3b8; }
.secondary { background: rgb(14 36 55 / 61%); border-color: #9babb3; }
.secondary:hover { background: #294a60; }
.explore {
  position: absolute; bottom: max(34px, env(safe-area-inset-bottom)); left: max(6vw, calc((100% - 1200px) / 2));
  display: inline-flex; align-items: center; gap: 10px; min-height: 44px; color: #edf0e9; font-size: 13px;
}
.explore span { display: grid; place-items: center; width: 31px; height: 31px; border: 1px solid #94a4ae; border-radius: 50%; }
.home-body {
  display: grid;
  gap: clamp(30px, 5vw, 72px);
  width: min(1200px, calc(100% - 72px));
  margin-inline: auto;
  padding-bottom: 24px;
}
.directory {
  padding: var(--sheet-padding);
  border-radius: 16px;
  background: var(--sheet-bg);
  scroll-margin-top: 20px;
}
.directory-heading, .card-heading {
  display: flex;
  align-items: center;
}

.directory-heading {
  gap: 20px;
  margin-bottom: 21px;
}

.directory h2 {
  font-size: clamp(22px, 2vw, 29px);
  font-weight: 650;
  letter-spacing: -.035em;
  line-height: 1.35;
}

.heading-rule { flex: 1; height: 1px; background: var(--whim-rule); }
.count { color: var(--whim-muted); font-size: 13px; }

.sections {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 18px;
}

.guide-card {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--whim-rule);
  border-radius: 13px;
  background: var(--whim-card);
  padding: clamp(19px, 2vw, 29px);
}

.card-heading { gap: 13px; }
.guide-card h3 { font-size: 21px; font-weight: 650; line-height: 1.4; }

.icon-tile {
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  border-radius: 11px;
}

.icon-tile svg { width: 23px; height: 23px; }
.deploy .icon-tile { background: #e1ecee; color: #2e6274; }
.manage .icon-tile { background: #e5ebdf; color: #50673e; }
.develop .icon-tile { background: #f6e8db; color: #944e2f; }

.guide-card p {
  margin-block: 16px 20px;
  color: var(--whim-muted);
  font-size: 14px;
  line-height: 1.8;
}

.guide-card ul {
  border-top: 1px solid var(--whim-rule);
  padding: 8px 0 0;
  margin: 0;
  list-style: none;
}

.guide-card a {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
  min-height: 36px;
  color: var(--whim-ink);
  font-size: 14px;
  line-height: 1.5;
  text-decoration: none;
}

.guide-card a span { color: var(--whim-muted); }
.guide-card a:hover { color: var(--vp-c-brand-1); text-decoration: underline; text-underline-offset: .24em; }
.field-guide a:focus-visible { outline: 2px solid var(--vp-c-brand-1); outline-offset: 4px; }
.hero-intro a:focus-visible { outline-color: #ffbc87; }
.home-footer { display: flex; justify-content: space-between; align-items: center; padding: 8px 20px; border-radius: 10px; background: rgb(10 28 42 / 85%); color: #f1f2ea; font-size: 13px; }
.home-footer a { padding: 10px 0; }
.home-footer a:hover { text-decoration: underline; }

@media (max-width: 780px) {
  .home-body { width: calc(100% - 32px); }
  .directory { padding: 20px 14px; }
  .sections { grid-template-columns: 1fr; gap: 12px; }
  .guide-card { padding: 23px; }
  .guide-card p { margin-block: 12px 16px; }
  .guide-card a { min-height: 44px; }
}
@media (max-width: 680px) and (orientation: portrait) {
  .hero-intro {
    align-content: end; padding: 0 24px max(105px, 16svh);
  }
  .hero-intro h1 { font-size: clamp(43px, 11vw, 59px); margin-block: 18px 16px; }
  .intro { max-width: 23em; font-size: 15px; }
  .wide-break { display: none; }
  .actions { gap: 9px; margin-top: 22px; }
  .action { padding-inline: 14px; gap: 10px; }
  .explore { left: 24px; bottom: max(18px, env(safe-area-inset-bottom)); }
  .directory-heading { gap: 12px; margin-bottom: 14px; }
}
@media (max-height: 500px) {
  .hero-intro { padding-block: 54px 12px; }
  .hero-intro h1 { margin-block: 9px; font-size: 42px; }
  .intro { font-size: 14px; line-height: 1.5; }
  .actions { margin-top: 12px; }
  .explore { display: none; }
}
</style>
