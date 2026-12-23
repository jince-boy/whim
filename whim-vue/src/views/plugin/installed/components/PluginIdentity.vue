<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/appIcon/AppIcon.vue'
import type { InstalledPlugin, MarketPlugin } from '../hooks/types'

const props = defineProps<{
  plugin: InstalledPlugin | MarketPlugin
  compact?: boolean
}>()

const failedLogo = ref<string>()
const logo = computed(() => props.plugin.logo !== failedLogo.value ? props.plugin.logo : undefined)
const initials = computed(() => Array.from(props.plugin.name.trim())[0]?.toUpperCase() || '?')
</script>

<template>
  <div class="identity" :class="{ compact: props.compact }">
    <img v-if="logo" class="plugin-logo" :src="logo" alt="" decoding="async" loading="lazy"
      referrerpolicy="no-referrer" @error="failedLogo = logo" />
    <span v-else class="plugin-logo placeholder" aria-hidden="true">{{ initials }}</span>
    <div class="identity-text">
      <div class="title-line">
        <span class="plugin-name"><n-ellipsis>{{ props.plugin.name }}</n-ellipsis></span>
        <n-tag size="small" :bordered="false">
          <n-ellipsis style="max-width: 88px">{{ props.plugin.version }}</n-ellipsis>
        </n-tag>
      </div>
      <div class="source">
        <n-text v-if="'official' in props.plugin && !props.plugin.official" type="warning">
          <AppIcon name="shield-question-mark" /> 第三方
        </n-text>
        <n-text v-else type="success"><AppIcon name="badge-check" /> 官方</n-text>
        <n-ellipsis>{{ props.plugin.pluginId }}</n-ellipsis>
      </div>
    </div>
  </div>
</template>

<style scoped>
.identity, .title-line, .source {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: 8px;
}

.identity {
  gap: 12px;
  font-size: var(--font-size);
  font-weight: var(--font-weight);
}

.plugin-logo {
  display: block;
  object-fit: contain;
  flex: none;
  width: 52px;
  height: 52px;
  border-radius: 14px;
}

.placeholder {
  display: grid;
  place-items: center;
  color: var(--primary-color);
  background: color-mix(in srgb, var(--primary-color) 12%, transparent);
  font-size: 22px;
  font-weight: var(--font-weight-strong);
  line-height: 1;
}

.identity-text, .plugin-name {
  min-width: 0;
}

.plugin-name {
  font-weight: var(--font-weight-strong);
}

.source {
  margin-top: 4px;
  color: var(--text-color-3);
}

.source > :first-child {
  flex: none;
}

.source > :last-child {
  border-left: 1px solid var(--divider-color);
  padding-left: 8px;
  line-height: 1.1;
  min-width: 0;
}

.compact {
  gap: 10px;
}

.compact .plugin-logo {
  width: 42px;
  height: 42px;
  border-radius: 11px;
  font-size: 18px;
}

.compact .source {
  margin-top: 1px;
  font-size: 13px;
}

@media (max-width: 480px) {
  .identity {
    gap: 8px;
  }

  .plugin-logo {
    width: 40px;
    height: 40px;
    border-radius: 11px;
  }
}
</style>
