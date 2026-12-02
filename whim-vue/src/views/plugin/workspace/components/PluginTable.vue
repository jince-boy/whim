<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import { usePluginTable, type TableProps } from '../hooks/usePluginTable'

const props = defineProps<TableProps>()
const { registerTable, create, filterValue, selectFilter, links, selected, showingDetail, display } = usePluginTable(props)
</script>

<template>
  <n-space vertical>
    <n-card v-if="page.filter" size="small">
      <n-radio-group :value="filterValue" :aria-label="page.filter.label" @update:value="selectFilter">
        <n-radio-button v-for="option in page.filter.options" :key="option.value" :value="option.value">
          {{ option.label }}
        </n-radio-button>
      </n-radio-group>
    </n-card>
    <DataTable @register="registerTable" @add="create" />
    <n-card v-if="links.length" size="small">
      <n-collapse><n-collapse-item title="客户端接口地址" name="links">
        <n-descriptions :column="1" label-placement="left">
          <n-descriptions-item v-for="link in links" :key="link.url" :label="link.label">
            <n-text code>{{ link.url }}</n-text>
          </n-descriptions-item>
        </n-descriptions>
      </n-collapse-item></n-collapse>
    </n-card>
    <n-drawer v-model:show="showingDetail" :width="'min(540px, 100vw)'">
      <n-drawer-content title="详情" closable>
        <n-descriptions v-if="selected" bordered :column="1">
          <n-descriptions-item v-for="column in page.details" :key="column.key" :label="column.label">
            <span class="plugin-detail-value">{{ display(column, selected) }}</span>
          </n-descriptions-item>
        </n-descriptions>
      </n-drawer-content>
    </n-drawer>
  </n-space>
</template>

<style scoped>
.plugin-detail-value { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
