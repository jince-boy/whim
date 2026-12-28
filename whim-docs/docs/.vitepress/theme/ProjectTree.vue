<script setup lang="ts">
import { computed, h, ref } from 'vue'
import { File, Folder, FolderOpen, GitBranch } from '@lucide/vue'
import {
  NButton, NCard, NFlex, NIcon, NText, NTree,
  type TreeOption, type TreeProps
} from 'naive-ui'
import { projectStructure, type ProjectEntry } from './projectStructure'

const expandedKeys = ref<string[]>([])
const expanded = computed(() => new Set(expandedKeys.value))
const directoryKeys: string[] = []

// 不同模块经常有同名的 config、model 等目录，用完整路径区分展开状态。
function buildOptions(entries: ProjectEntry[], parent = ''): TreeOption[] {
  return entries.map(({ name, description, children }) => {
    const key = parent + name
    if (children) directoryKeys.push(key)
    return {
      key,
      label: name,
      description,
      children: children && buildOptions(children, key)
    }
  })
}

const options = buildOptions(projectStructure)

const renderPrefix: TreeProps['renderPrefix'] = ({ option }) => {
  const directory = option.label!.endsWith('/')
  const icon = directory ? (expanded.value.has(String(option.key)) ? FolderOpen : Folder) : File
  return h(NIcon, { size: 17, depth: directory ? 2 : 3 }, { default: () => h(icon) })
}

const renderLabel: TreeProps['renderLabel'] = ({ option }) => {
  // 窄屏优先在路径分隔处换行，保留目录名末尾的斜杠。
  const parts = option.label!.split(/(?<=\/)(?=.)/)
  return h('span', { class: 'entry-label' }, [
    h('span', { class: 'entry-name' }, parts.flatMap((part, index) => index ? [h('wbr'), part] : [part])),
    h(NText, { depth: 3 }, { default: () => option.description })
  ])
}

const nodeProps: TreeProps['nodeProps'] = ({ option }) => ({
  role: 'treeitem',
  class: option.children ? 'directory' : 'leaf',
  'aria-expanded': option.children ? expanded.value.has(String(option.key)) : undefined
})
</script>

<template>
  <NCard class="project-tree" size="medium">
    <NFlex align="center" justify="space-between" :size="8" class="toolbar">
      <NFlex align="center" :size="8">
        <NIcon :size="17"><GitBranch /></NIcon>
        <NText strong>whim</NText>
      </NFlex>
      <NFlex :size="4">
        <NButton
          size="small" quaternary
          :disabled="expandedKeys.length === directoryKeys.length"
          @click="expandedKeys = [...directoryKeys]"
        >全部展开</NButton>
        <NButton
          size="small" quaternary
          :disabled="!expandedKeys.length"
          @click="expandedKeys = []"
        >全部收起</NButton>
      </NFlex>
    </NFlex>
    <NTree
      v-model:expanded-keys="expandedKeys"
      role="tree"
      aria-label="项目目录"
      :data="options"
      :node-props="nodeProps"
      :render-label="renderLabel"
      :render-prefix="renderPrefix"
      :selectable="false"
      :indent="18"
      block-line
      expand-on-click
      show-line
    />
  </NCard>
</template>

<style scoped>
.project-tree {
  container-type: inline-size;
  margin-top: 1.5rem;
}

.toolbar {
  padding: 0 2px 10px;
  border-bottom: 1px solid var(--vp-c-divider);
  margin-bottom: 8px;
}

.project-tree :deep(.n-tree-node-content),
.project-tree :deep(.n-tree-node-content__text) {
  flex: 1;
  min-width: 0;
}

.project-tree :deep(.entry-label) {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 48cqi;
  gap: 12px;
  align-items: center;
  padding-block: 4px;
  overflow-wrap: anywhere;
  white-space: normal;
  text-wrap: pretty;
}

.project-tree :deep(.entry-name) {
  font-family: var(--vp-font-family-mono);
  text-wrap: balance;
}

.project-tree :deep(.leaf),
.project-tree :deep(.leaf .n-tree-node-content) {
  cursor: default;
}

@container (max-width: 42rem) {
  .project-tree :deep(.n-tree-node-content) {
    align-items: flex-start;
  }

  .project-tree :deep(.n-tree-node-content__prefix) {
    padding-top: 6px;
  }

  .project-tree :deep(.entry-label) {
    grid-template-columns: minmax(0, 1fr);
    gap: 2px;
  }
}
</style>
