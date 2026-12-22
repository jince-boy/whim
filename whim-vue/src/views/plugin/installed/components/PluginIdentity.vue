<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import type { InstalledPlugin, MarketPlugin } from '../hooks/types'

const props = defineProps<{
  plugin: InstalledPlugin | MarketPlugin
}>()
</script>

<template>
  <div class="identity">
    <div class="package-icon" aria-hidden="true">
      <AppIcon name="package" :size="28" :stroke-width="1.7" />
    </div>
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

.package-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 52px;
  height: 52px;
  border-radius: 14px;
  color: #fff;
  background:
    linear-gradient(135deg, #ffffff30, transparent 56%),
    linear-gradient(145deg, #18bb8c, #008466);
  box-shadow: inset 0 1px 1px #ffffff45, inset 0 -2px 4px #003b3420;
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

@media (max-width: 480px) {
  .identity {
    gap: 8px;
  }

  .package-icon {
    width: 40px;
    height: 40px;
    border-radius: 11px;
  }
}
</style>
