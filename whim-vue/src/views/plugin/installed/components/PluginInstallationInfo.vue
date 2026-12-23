<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { formatFileSize } from '@/utils/file'
import type { InstalledPlugin, PluginDetail } from '../hooks/types'

const props = defineProps<{
  installation: InstalledPlugin
  migrations?: PluginDetail['manifest']['migrations']
}>()
const emit = defineEmits<{ copy: [digest: string] }>()
</script>

<template>
  <div class="installation">
    <dl class="overview">
      <div>
        <dt>安装时间</dt>
        <dd>{{ props.installation.createTime }}</dd>
      </div>
      <div>
        <dt>安装包大小</dt>
        <dd>{{ formatFileSize(props.installation.packageSize) }}</dd>
      </div>
      <div>
        <dt>插件来源</dt>
        <dd>{{ props.installation.official ? '官方 GitHub 仓库（已核验）' : '第三方（未经官方核验）' }}</dd>
      </div>
      <div>
        <dt>已授权能力</dt>
        <dd>{{ props.installation.grantedCapabilityCount }} 项</dd>
      </div>
    </dl>
    <section>
      <h3><AppIcon name="package" :size="17" />安装包校验值 <span>SHA-256</span></h3>
      <div class="digest">
        <code>{{ props.installation.sha256 }}</code>
        <n-button quaternary size="small" title="复制安装包校验值" aria-label="复制安装包校验值"
          @click="emit('copy', props.installation.sha256)">
          <template #icon><AppIcon name="copy" /></template>
        </n-button>
      </div>
    </section>
    <section v-if="props.migrations && Object.keys(props.migrations).length">
      <h3><AppIcon name="database" :size="17" />迁移脚本 <span>{{ Object.keys(props.migrations).length }} 项</span></h3>
      <ul class="scripts">
        <li v-for="(digest, file) in props.migrations" :key="file">
          <div>
            <div class="filename"><AppIcon name="file-code" :size="15" /><bdi>{{ file }}</bdi></div>
            <code>{{ digest }}</code>
          </div>
          <n-button quaternary size="small" title="复制脚本 SHA-256 校验值" :aria-label="`复制 ${file} 的 SHA-256 校验值`"
            @click="emit('copy', digest)">
            <template #icon><AppIcon name="copy" /></template>
          </n-button>
        </li>
      </ul>
    </section>
  </div>
</template>

<style scoped>
.installation {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 22px;
}

.overview {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: 14px 24px;
  padding: 16px;
  background: var(--action-color);
  border-radius: 8px;
}

.overview > div {
  display: grid;
  grid-template-columns: 6em 1fr;
  gap: 10px;
}

dt, h3 span, .filename > svg {
  color: var(--text-color-3);
}

h3, .filename, .digest, .scripts li {
  display: flex;
  align-items: center;
  gap: 8px;
}

h3 {
  font-size: inherit;
  font-weight: var(--font-weight-strong);
  margin-bottom: 10px;
}

h3 span {
  font-size: 12px;
  font-weight: var(--font-weight);
}

.digest, .scripts {
  border: 1px solid var(--divider-color);
  border-radius: 8px;
  list-style: none;
}

.digest, .scripts li {
  justify-content: space-between;
  padding: 10px 10px 10px 14px;
}

.scripts li + li {
  border-top: 1px solid var(--divider-color);
}

.filename {
  margin-bottom: 4px;
  text-wrap: balance;
}

code {
  display: block;
  color: var(--text-color-2);
  font-size: 13px;
  word-break: break-all;
  text-wrap: balance;
  user-select: all;
}

@media (max-width: 660px) {
  .overview {
    grid-template-columns: 1fr;
    gap: 10px;
    padding: 12px;
  }

  .overview > div {
    grid-template-columns: 5em 1fr;
  }

  .filename {
    font-size: 13px;
  }

  code {
    font-size: 12px;
  }
}
</style>
