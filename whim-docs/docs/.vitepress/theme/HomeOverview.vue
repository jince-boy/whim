<script setup lang="ts">
import { withBase } from 'vitepress'
import { guides } from '../catalog.mts'

const topics = [
  {
    ...guides.deployment,
    icon: 'server',
    description: ['用 Docker Compose', '部署前后端服务。']
  },
  {
    ...guides.organization,
    icon: 'tree',
    description: ['创建部门和岗位，', '指定部门负责人。']
  },
  {
    ...guides.users,
    icon: 'users',
    description: ['为用户分配角色，', '核对数据访问范围。']
  },
  {
    ...guides.encryption,
    icon: 'shield',
    description: ['获取服务端公钥，', '加密 JSON 请求体。']
  },
  {
    ...guides.events,
    icon: 'radio',
    description: ['订阅和发布事件，', '向在线用户发消息。']
  }
]
</script>

<template>
  <section aria-labelledby="directory-title">
    <div class="heading">
      <h2 id="directory-title">文档导航</h2>
      <a href="#questions">常见问题 <span aria-hidden="true" class="vpi-arrow-down" /></a>
    </div>

    <ul>
      <li v-for="topic in topics" :key="topic.link">
        <a class="topic" :class="topic.icon" :href="withBase(topic.link)">
          <span class="symbol" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <g v-if="topic.icon === 'server'">
                <rect x="3" y="3" width="18" height="7" rx="2" />
                <rect x="3" y="14" width="18" height="7" rx="2" />
                <path d="M7 6.5h.5M7 17.5h.5M15 6.5h2M15 17.5h2" />
              </g>
              <g v-else-if="topic.icon === 'tree'">
                <rect x="9" y="2" width="6" height="6" rx="1.5" />
                <rect x="2" y="16" width="6" height="6" rx="1.5" />
                <rect x="16" y="16" width="6" height="6" rx="1.5" />
                <path d="M12 8v4M5 16v-2a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v2" />
              </g>
              <g v-else-if="topic.icon === 'users'">
                <circle cx="9" cy="7.5" r="3.75" />
                <path d="M2 20v-1a5 5 0 0 1 5-5h4a5 5 0 0 1 5 5v1M16 4a3.7 3.7 0 0 1 0 7M18 14a5 5 0 0 1 4 5v1" />
              </g>
              <g v-else-if="topic.icon === 'shield'">
                <path d="M12 2c3 2 6 3 8 3v6q0 7-8 11-8-4-8-11V5q4 0 8-3Z" />
                <path d="m8.5 11.7 2.5 2.5 4.8-5" />
              </g>
              <g v-else>
                <circle cx="12" cy="12" r="2" />
                <path d="M7.8 7.8a6 6 0 0 0 0 8.4m8.4-8.4a6 6 0 0 1 0 8.4M5 5a10 10 0 0 0 0 14M19 5a10 10 0 0 1 0 14" />
              </g>
            </svg>
          </span>
          <h3>{{ topic.text }}</h3>
          <p><span v-for="phrase in topic.description" :key="phrase">{{ phrase }}</span></p>
          <span class="vpi-arrow-right" aria-hidden="true" />
        </a>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.heading,
.heading a {
  display: flex;
  align-items: center;
}

.heading {
  justify-content: space-between;
  margin-bottom: 1rem;
}

h2 {
  font-size: 1.5rem;
  font-weight: 700;
}

.heading a {
  gap: .375rem;
  min-height: 2.75rem;
  font-size: .875rem;
  color: var(--manual-muted);
}

.heading a:hover {
  color: var(--manual-green);
}

ul {
  display: grid;
  gap: .875rem;
}

.server { --accent: #068056; }
.tree { --accent: #326bd6; }
.users { --accent: #9656cd; }
.shield { --accent: #cf731c; }
.radio { --accent: #088899; }

.topic {
  display: grid;
  grid-template-columns: auto 1fr auto;
  align-items: center;
  gap: .3rem 1rem;
  height: 100%;
  padding: 1rem;
  border-radius: 1rem;
  border: 1px solid var(--manual-line);
  background: var(--manual-panel);
  box-shadow: 0 3px 8px rgb(26 53 37 / 3%);
  transition: border-color .2s, box-shadow .2s, transform .2s;
}

.symbol {
  grid-row: span 2;
  display: grid;
  place-items: center;
  width: 2.875rem;
  height: 2.875rem;
  border-radius: .875rem;
  color: var(--accent);
  background: color-mix(in srgb, var(--accent) 10%, transparent);
}

.dark .symbol {
  color: color-mix(in srgb, var(--accent) 48%, white);
  background: color-mix(in srgb, var(--accent) 22%, transparent);
}

.symbol svg {
  width: 53%;
}

h3 {
  font-size: 1.125rem;
  font-weight: 650;
  line-height: 1.4;
}

p {
  grid-column: 2;
  font-size: .875rem;
  color: var(--manual-muted);
  line-height: 1.7;
  text-wrap: balance;
}

p span {
  display: inline-block;
}

.server p span:first-child {
  margin-inline-end: .25em;
}

.topic .vpi-arrow-right {
  grid-area: 1 / 3 / 3;
  font-size: 1.125rem;
  color: var(--manual-muted);
  transition: transform .2s;
}

.topic:hover {
  border-color: color-mix(in srgb, var(--accent) 45%, var(--manual-line));
  box-shadow: 0 8px 22px rgb(26 53 37 / 7%);
  transform: translateY(-3px);
}

.topic:hover .vpi-arrow-right {
  color: var(--manual-green);
  transform: translateX(3px);
}

.topic:active {
  transform: scale(.98);
}

@media (42rem <= width < 64rem) {
  ul {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  li:first-child {
    grid-column: 1 / -1;
  }
}

@media (min-width: 64rem) {
  ul {
    grid-template-columns: repeat(5, minmax(0, 1fr));
    gap: 1rem;
  }

  .topic {
    grid-template-columns: 1fr auto;
    align-content: start;
    gap: 0;
    padding: clamp(1.125rem, 1.65vw, 1.5rem);
  }

  .symbol {
    grid-row: 1;
  }

  .topic .vpi-arrow-right {
    grid-area: 1 / 2;
  }

  h3,
  p {
    grid-column: 1 / -1;
  }

  h3 {
    margin-block: 1.25rem .5rem;
  }
}

@media (prefers-reduced-motion: no-preference) {
  li {
    animation: reveal .35s .12s ease-out backwards;
  }

  @keyframes reveal {
    from { opacity: 0; transform: translateY(6px); }
  }
}

@media (prefers-reduced-motion: reduce) {
  .topic,
  .topic .vpi-arrow-right {
    transition: none;
  }
}
</style>
