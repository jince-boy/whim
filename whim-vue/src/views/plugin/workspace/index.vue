<script setup lang="ts">
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import PluginCollection from './components/PluginCollection.vue'
import JavaWorkspace from './components/JavaWorkspace.vue'
import { useWorkspace } from './hooks/useWorkspace'

const { workspace, application, pluginId, collection, error, selected, action, choices, fields, pending, result, selectFile, submit, reloadWorkspace } = useWorkspace()
</script>

<template>
  <div class="workspace">
    <n-alert v-if="error" type="warning">
      {{ error }}
      <n-button v-if="!workspace" text type="primary" @click="reloadWorkspace">重新加载插件</n-button>
    </n-alert>
    <JavaWorkspace v-if="application" :key="application.activation" :plugin-id="pluginId" :workspace="application"
      @reload="reloadWorkspace" />
    <PluginCollection v-else-if="workspace && collection?.[1].view" :key="workspace.revision"
      :plugin-id="pluginId" :workspace="workspace" :operation="collection[0]" :view="collection[1].view" />
    <n-card v-else-if="workspace" :title="workspace.name" :bordered="false">
      <template #header-extra><n-tag size="small">{{ workspace.version }}</n-tag></template>
      <n-empty v-if="!choices.length" description="当前账号没有可用操作，请检查插件授权及角色权限" />
      <n-form v-else-if="action" label-placement="top" class="action-form" :disabled="pending">
        <n-form-item label="可用操作">
          <n-select v-model:value="selected" :options="choices" :disabled="pending" />
        </n-form-item>
        <n-alert v-if="action.url" type="info" class="url">将由宿主读取 {{ action.url }}</n-alert>
        <n-form-item v-if="action.action === 'files.download'" label="本人上传的附件标识" required>
          <n-input v-model:value="fields.fileKey" maxlength="32" />
        </n-form-item>
        <n-form-item v-for="(field, code) in action.fields" :key="code" :label="field.title" :required="field.required">
          <n-select v-if="field.type === 'boolean'" v-model:value="fields[code]"
            :options="[{ label: '是', value: 'true' }, { label: '否', value: 'false' }]" />
          <n-input v-else v-model:value="fields[code]" :maxlength="4096"
            :placeholder="field.type === 'ids' ? '多个账号 ID 以逗号分隔' : field.type === 'integer' ? '请输入整数' : '请输入'" />
        </n-form-item>
        <n-form-item v-if="action.acceptFile" label="上传附件（最多 20 MiB）" :required="!action.optionalFile">
          <input :key="selected" type="file" :disabled="pending" @change="selectFile" />
        </n-form-item>
        <n-button type="primary" :loading="pending" @click="submit">{{ action.title }}</n-button>
      </n-form>
    </n-card>
    <PageLoading v-else-if="!error" />
    <n-card v-if="result && !collection" title="操作结果" :bordered="false">
      <pre>{{ result }}</pre>
    </n-card>
  </div>
</template>

<style scoped>
.workspace { display: grid; gap: 12px; min-width: 0; grid-template-columns: minmax(0, 1fr); }
.action-form { max-width: 640px; }
.url { margin-bottom: 16px; overflow-wrap: anywhere; }
pre { white-space: pre-wrap; overflow-wrap: anywhere; max-height: 52vh; overflow-y: auto; }
</style>
