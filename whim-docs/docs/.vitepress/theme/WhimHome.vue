<script setup lang="ts">
import { useData, withBase } from 'vitepress'
import { VPIcon } from 'vitepress/theme'
import { guides } from '../catalog.mts'
import architecture from './assets/whim-architecture.svg'

const { frontmatter, page } = useData()
</script>

<template>
  <main class="home">
    <section class="hero" aria-labelledby="home-title">
      <div class="intro">
        <h1 id="home-title">
          <span>{{ frontmatter.hero.name }}</span>
          {{ frontmatter.hero.text }}
        </h1>
        <p>{{ page.description }}</p>
        <div class="actions">
          <a class="start" :href="withBase(guides.start.link)">
            {{ guides.start.text }} <span class="vpi-arrow-right" aria-hidden="true" />
          </a>
          <a href="https://github.com/jince-boy/whim" target="_blank" rel="noopener noreferrer" aria-label="在 GitHub 查看 Whim 源码（新窗口打开）">
            <VPIcon icon="simple-icons:github" aria-hidden="true" /> GitHub
          </a>
        </div>
      </div>
      <div class="artwork" aria-hidden="true">
        <img :src="architecture" width="640" height="500" alt="" fetchpriority="high" />
      </div>
    </section>

    <section class="features" aria-label="框架功能">
      <div v-for="feature in frontmatter.features" :key="feature.title">
        <h2>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <g v-if="feature.icon === 'permissions'">
              <path d="M12 2c3 2 6 3 8 3v6q0 7-8 11-8-4-8-11V5q4 0 8-3Z" />
              <path d="m8.5 11.7 2.5 2.5 4.8-5" />
            </g>
            <g v-else-if="feature.icon === 'modules'">
              <rect x="3" y="4" width="7" height="7" rx="1.5" />
              <rect x="3" y="15" width="7" height="7" rx="1.5" />
              <rect x="14" y="15" width="7" height="7" rx="1.5" />
              <path d="m14 6 4-4 4 4-4 4Z" />
            </g>
            <g v-else-if="feature.icon === 'monitor'">
              <rect x="2" y="4" width="20" height="14" rx="2.5" />
              <path d="M6 11h3l2-4 2 8 2-4h3m-6 7v3m-4 0h8" />
            </g>
            <g v-else-if="feature.icon === 'security'">
              <rect x="4" y="10" width="16" height="12" rx="2.5" />
              <path d="M7 10V7a5 5 0 0 1 10 0v3m-5 5v2" />
            </g>
            <g v-else-if="feature.icon === 'data'">
              <ellipse cx="12" cy="5.5" rx="8.5" ry="3.5" />
              <path d="M3.5 5.5v13c0 4.7 17 4.7 17 0v-13M3.5 12c0 4.7 17 4.7 17 0" />
            </g>
            <g v-else-if="feature.icon === 'release'">
              <path d="M3 10a9 9 0 0 1 15.4-4.4L21 8m0-5v5h-5M21 14a9 9 0 0 1-15.4 4.4L3 16m0 5v-5h5" />
              <path d="m9 12 2 2 4-4" />
            </g>
          </svg>
          {{ feature.title }}
        </h2>
        <p>{{ feature.details }}</p>
      </div>
    </section>
  </main>
</template>

<style scoped>
.home {
  width: min(var(--home-width), 100% - 3rem);
  margin: auto;
}

.hero {
  display: grid;
  align-items: center;
  padding-block: 3rem 1rem;
  gap: 1rem;
  text-align: center;
}

h1 {
  font-weight: 750;
  font-size: clamp(1.5rem, 7.5vw, 3rem);
  line-height: 1.3;
  letter-spacing: -.035em;
}

h1 span {
  display: block;
  margin-bottom: .16em;
  color: var(--vp-c-brand-1);
  font-size: 2em;
  font-weight: 800;
  letter-spacing: -.04em;
  line-height: 1.06;
}

p {
  color: var(--vp-c-text-2);
  line-height: 1.85;
  text-wrap: pretty;
}

.intro p {
  max-width: 29em;
  margin: 1.25rem auto 0;
  font-size: clamp(1rem, 1.45vw, 1.1875rem);
  text-wrap: balance;
}

.actions,
.actions a {
  display: flex;
  justify-content: center;
  align-items: center;
}

.actions {
  flex-wrap: wrap;
  gap: .875rem;
  margin-top: 1.875rem;
}

.actions a {
  min-height: 3rem;
  padding-inline: clamp(.875rem, 3vw, 1.625rem);
  gap: .625rem;
  border-radius: .75rem;
  border: 1px solid var(--vp-c-divider);
  font-size: 1rem;
  font-weight: 600;
  transition: background-color .2s, border-color .2s, transform .2s;
}

.actions span {
  font-size: 1.25rem;
}

.actions a:hover {
  background: var(--home-tint);
  border-color: var(--vp-c-brand-1);
  transform: translateY(-2px);
}

.actions a:active {
  transform: scale(.97);
}

.actions a:focus-visible {
  outline: 3px solid var(--vp-c-brand-1);
  outline-offset: 4px;
}

.actions .start {
  color: var(--home-action-text);
  background: var(--home-action);
  border-color: transparent;
  box-shadow: 0 5px 14px rgb(0 140 100 / 14%);
}

.actions .start:hover {
  background: color-mix(in srgb, var(--home-action) 88%, var(--vp-c-text-1));
  border-color: transparent;
}

.artwork {
  width: min(100%, 24rem);
  margin-inline: auto;
  background: radial-gradient(ellipse, var(--home-tint), transparent 70%);
}

.artwork img {
  width: 100%;
  height: auto;
}

.features {
  display: grid;
  row-gap: clamp(2.75rem, 5.5vw, 4.5rem);
  column-gap: clamp(1.5rem, 4.5vw, 4.5rem);
  border-top: 1px solid var(--vp-c-divider);
  padding-block: clamp(3rem, 5.5vw, 5rem) clamp(4rem, 7vw, 6.5rem);
}

h2 {
  display: flex;
  align-items: center;
  gap: .875rem;
  font-size: clamp(1.125rem, 1.6vw, 1.25rem);
  font-weight: 650;
  line-height: 1.5;
}

h2 svg {
  flex: none;
  width: 2.5rem;
  height: 2.5rem;
  padding: .5rem;
  border-radius: .75rem;
  color: var(--vp-c-brand-1);
  background: var(--home-tint);
}

.features p {
  margin-top: 1rem;
  font-size: .9375rem;
}

@media (min-width: 40rem) {
  .features {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (min-width: 48rem) {
  .home {
    width: min(var(--home-width), 100% - 4rem);
  }

  .hero {
    grid-template-columns: 1fr 1fr;
    padding-block: clamp(3.75rem, 7vh, 6rem);
    text-align: left;
  }

  h1 {
    font-size: clamp(2.2rem, 4.2vw, 3.375rem);
  }

  .intro p {
    margin-inline: 0;
  }

  .actions {
    justify-content: flex-start;
  }

  .artwork {
    width: 100%;
  }
}

@media (min-width: 60rem) {
  .features {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (prefers-reduced-motion: no-preference) {
  .intro, .artwork, .features {
    animation: arrive .42s ease-out backwards;
  }

  .artwork {
    animation-delay: 70ms;
  }

  .features {
    animation-delay: 130ms;
  }

  @keyframes arrive {
    from { transform: translateY(6px); opacity: 0; }
  }
}

@media (prefers-reduced-motion: reduce) {
  .actions a {
    transition: none;
  }
}
</style>
