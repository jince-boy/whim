<script setup lang="ts">
import { NEl } from 'naive-ui'
import { RouterLink } from 'vue-router'
import AppIcon from '@/components/appIcon/AppIcon.vue'
import systemSetting from '@/config/SystemSetting'
import { version } from '../../../package.json'
import FrameworkArtwork from './components/FrameworkArtwork.vue'
import { technologyGroups } from './homeContent'
import { useHome } from './hooks/useHome'

defineOptions({ name: 'HomePage' })

const { sections } = useHome()
</script>

<template>
  <div class="framework-home">
    <n-el tag="article" class="overview">
      <header class="introduction panel">
        <div class="intro-copy">
          <h1>
            <span>{{ systemSetting.title }}</span>
            通用后台框架
            <small>v{{ version }}</small>
          </h1>
          <p>{{ systemSetting.description }}。基于 Spring Boot 4 和 Vue 3，支持请求加密、插件扩展与分布式调度。</p>
        </div>
        <FrameworkArtwork class="illustration" />
      </header>

      <section class="panel capabilities" aria-label="框架能力与快捷入口">
        <h2>框架能力</h2>
        <div class="feature-grid">
          <section v-for="item in sections" :key="item.title" class="feature">
            <h3>
              <span class="feature-icon"><AppIcon :name="item.icon" :size="19" /></span>
              {{ item.title }}
            </h3>
            <p>{{ item.description }}</p>
            <div v-if="item.links.length" class="shortcuts">
              <RouterLink v-for="link in item.links" :key="link.key" :to="link.target">
                {{ link.name }}
                <AppIcon v-if="item.links.length === 1" name="arrow-right" :size="14" />
              </RouterLink>
            </div>
          </section>
        </div>
      </section>

      <section class="panel technologies" aria-label="技术栈">
        <section v-for="group in technologyGroups" :key="group.title" class="technology-group">
          <h2><AppIcon :name="group.icon" :size="18" />{{ group.title }}</h2>
          <dl>
            <div v-for="[technology, purpose] in group.items" :key="technology">
              <dt>{{ technology }}</dt>
              <dd>{{ purpose }}</dd>
            </div>
          </dl>
        </section>
      </section>
    </n-el>
  </div>
</template>

<style scoped>
.framework-home {
  min-width: 0;
  container-type: inline-size;
}

.overview {
  --inset: clamp(16px, 1.8cqw, 24px);
  --accent: color-mix(in srgb, var(--primary-color) 74%, var(--text-color-1));
  --tint: color-mix(in srgb, var(--primary-color) 10%, var(--card-color));
  display: grid;
  gap: 12px;
  color: var(--text-color-1);
  overflow-wrap: anywhere;
}

.panel {
  min-width: 0;
  padding: var(--inset);
  border: 1px solid var(--divider-color);
  border-radius: 8px;
  background: var(--card-color);
}

.introduction {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-block: 0;
  overflow: hidden;
  background: linear-gradient(105deg, var(--card-color) 30%, var(--tint));
}

.intro-copy {
  padding-block: clamp(20px, 2cqw, 36px);
}

h1, h2, h3 {
  display: flex;
  align-items: center;
  gap: 10px;
  font-weight: 600;
  line-height: 1.4;
}

h1 {
  flex-wrap: wrap;
  font-size: clamp(22px, 2.35cqw, 32px);
  letter-spacing: -0.02em;
}

h1 span {
  color: var(--accent);
  font-weight: 750;
}

h1 small {
  padding: 3px 8px;
  border-radius: 6px;
  color: var(--accent);
  background: var(--tint);
  font: 500 12px/1.45 var(--app-font-family-mono);
  letter-spacing: normal;
}

p {
  color: var(--text-color-2);
  line-height: 1.75;
}

.introduction p {
  margin-top: 10px;
  max-width: 46em;
  text-wrap: pretty;
  font-size: clamp(14px, 1.2cqw, 16px);
}

h2 {
  font-size: 18px;
}

.feature-grid, .technologies {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.feature-grid {
  margin-top: 16px;
  gap: clamp(12px, 1cqw, 16px);
}

.feature {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: clamp(14px, 1.4cqw, 20px);
  border-radius: 8px;
  border: 1px solid var(--divider-color);
}

h3 {
  font-size: 16px;
}

.feature-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: var(--tint);
  color: var(--accent);
}

.feature p {
  font-size: clamp(13px, 1cqw, 14px);
  text-wrap: pretty;
}

.shortcuts {
  display: flex;
  flex-wrap: wrap;
  gap: 2px clamp(10px, 1.35cqw, 22px);
  margin-top: auto;
}

.shortcuts a {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding-block: 3px;
  border-radius: 4px;
  font-weight: 500;
  font-size: 13px;
  color: var(--accent);
  transition: color 150ms, transform 150ms, background-color 150ms;
}

.shortcuts a:hover {
  color: var(--primary-color);
  text-decoration: underline;
  text-underline-offset: 4px;
  transform: translateY(-1px);
}

.shortcuts a:active {
  transform: scale(0.97);
}

.shortcuts a:focus-visible {
  outline: 2px solid var(--primary-color);
  outline-offset: 3px;
}

.technologies {
  column-gap: var(--inset);
}

.technology-group + .technology-group {
  padding-left: var(--inset);
  border-left: 1px solid var(--divider-color);
}

.technology-group .whim-icon {
  color: var(--accent);
}

dl {
  margin-top: 14px;
  font-size: 13px;
}

dl > div {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 12px;
  padding-block: 5px;
}

dt {
  font-weight: 500;
}

dd {
  color: var(--text-color-2);
  text-align: right;
}

@container (min-width: 1770px) {
  dl {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    column-gap: 32px;
  }
}

@media (prefers-reduced-motion: no-preference) {
  .panel {
    animation: enter 240ms ease-out backwards;
  }

  .capabilities {
    animation-delay: 45ms;
  }

  .technologies {
    animation-delay: 90ms;
  }

  @keyframes enter {
    from {
      transform: translateY(5px);
      opacity: 0;
    }
  }
}

@container (max-width: 940px) {
  .feature-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .feature:last-child:nth-child(odd) {
    grid-column: 1 / -1;
  }

  .technologies {
    grid-template-columns: minmax(0, 1fr);
    gap: 20px;
  }

  .technology-group + .technology-group {
    border: 0;
    padding: 0;
  }

  dl {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    column-gap: 32px;
  }
}

@container (max-width: 630px) {
  .illustration {
    display: none;
  }

  .feature-grid, dl {
    grid-template-columns: minmax(0, 1fr);
  }

}

@container (max-width: 300px) {
  .overview {
    --inset: 10px;
  }

  .feature {
    padding: 12px 0;
    border: 0;
    border-top: 1px solid var(--divider-color);
    border-radius: 0;
  }

  .feature-grid, h1 {
    gap: 4px;
  }

  h1, h2, h3 {
    flex-wrap: wrap;
    font-size: 16px;
  }

  .feature-icon {
    display: none;
  }

  dl > div {
    display: block;
  }

  dd {
    text-align: left;
  }
}

@media (pointer: coarse), (max-width: 760px) {
  .shortcuts a {
    box-sizing: border-box;
    min-height: 44px;
  }
}
</style>
