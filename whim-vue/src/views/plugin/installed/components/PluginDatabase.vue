<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import type { PluginDetail } from '../hooks/types'

const props = defineProps<{ manifest: PluginDetail['manifest']; writes: string }>()
</script>

<template>
  <section class="database">
    <n-flex align="center" :size="8">
      <AppIcon name="database" />
      <strong>MySQL 访问范围</strong>
      <n-tag :type="props.writes ? 'warning' : 'info'" size="small" :bordered="false">
        {{ props.writes || '仅查询' }}
      </n-tag>
    </n-flex>
    <n-collapse>
      <n-collapse-item v-for="(table, name) in props.manifest.database" :key="name" :name="name" :title="name">
        <n-text depth="2">
          {{ { role: '按操作对应的角色范围过滤', owner: '只允许本人数据', sequence: '共享版本计数，只增不减' }[table.scope] }}
        </n-text>
        <n-list>
          <n-list-item v-for="(rule, code) in table.operations" :key="code">
            <strong>{{ props.manifest.operations[code]?.title || code }}</strong>
            <n-tag v-if="rule.public" size="small" type="warning">公开只读 · 仅限已发布</n-tag>
            <div v-if="rule.select">查询　{{ rule.select.join('、') }}</div>
            <div v-if="rule.insert">新增　{{ rule.insert.join('、') }}</div>
            <div v-if="rule.update">修改　{{ rule.update.join('、') }}</div>
            <div v-if="rule.delete">允许按主键逻辑删除</div>
          </n-list-item>
        </n-list>
      </n-collapse-item>
    </n-collapse>
  </section>
</template>

<style scoped>
.database {
  display: grid;
  gap: 12px;
  padding: 14px;
  border-radius: 8px;
  background: var(--action-color);
}
</style>
