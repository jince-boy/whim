<script setup lang="ts">
import { NButton, NForm, NFormItem, NFormItemGi, NGrid, NInput, NInputNumber, NSelect, NText, NUpload } from 'naive-ui'
import { platforms, type Release } from './hooks/types'
import { useReleaseForm } from './hooks/useReleaseForm'

const props = defineProps<{ current?: Release }>()
const { formRef, formModel, rules, accept, files, selectFiles } = useReleaseForm(props.current)
defineExpose({ formRef, formModel })
</script>

<template>
  <div>
    <n-form ref="formRef" :model="formModel" :rules="rules" label-placement="top">
      <n-grid :cols="2" :x-gap="16">
        <n-form-item-gi label="发布平台" path="platform">
          <n-select v-model:value="formModel.platform" :options="platforms" :disabled="!!current"
            @update:value="selectFiles([])" />
        </n-form-item-gi>
        <n-form-item-gi label="版本名称" path="versionName">
          <n-input v-model:value="formModel.versionName" maxlength="64" placeholder="如 2.1.0" />
        </n-form-item-gi>
        <n-form-item-gi label="版本码" path="versionCode">
          <n-input-number v-model:value="formModel.versionCode" :disabled="!!current" :precision="0"
            :min="1" :max="2147483647" placeholder="高于已有版本" />
        </n-form-item-gi>
        <n-form-item-gi label="最低支持版本码" path="minimumVersionCode">
          <n-input-number v-model:value="formModel.minimumVersionCode" :precision="0"
            :min="0" :max="2147483647" placeholder="低于此值强制更新" />
        </n-form-item-gi>
      </n-grid>
      <n-form-item label="更新说明" path="releaseNotes">
        <n-input v-model:value="formModel.releaseNotes" type="textarea" :rows="4" maxlength="2000" show-count />
      </n-form-item>
      <n-form-item label="安装文件" path="file">
        <div>
          <n-upload :file-list="files" :default-upload="false" :max="1" :accept="accept"
            @update:file-list="selectFiles">
            <n-button>{{ current ? '替换文件' : '选择文件' }}</n-button>
          </n-upload>
          <n-text depth="3">{{ accept }}，最大 20 MiB。低于最低支持版本码的客户端将被要求更新。</n-text>
          <div v-if="current && !files.length">保留 {{ current.fileName }}</div>
        </div>
      </n-form-item>
    </n-form>
  </div>
</template>
