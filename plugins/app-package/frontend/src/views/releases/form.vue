<script setup lang="ts">
import { NAlert, NForm, NFormItem, NInput, NInputNumber, NRadioButton, NRadioGroup, NText } from 'naive-ui'
import { formatFileSize } from '@whim/plugin-sdk'
import { useReleaseForm } from './hooks/useReleaseForm'
import type { Platform, Release } from './hooks/types'

const props = defineProps<{ platform: Platform; allowFiles: boolean; row?: Release }>()
const { formRef, formModel, rules, methods, forced, selectFile } =
  useReleaseForm(props.platform, props.allowFiles, props.row)
defineExpose({ formRef, formModel })
</script>

<template>
  <NForm ref="formRef" :model="formModel" :rules="rules" label-placement="top">
    <div class="versions">
      <NFormItem label="版本名称" path="versionName">
        <NInput v-model:value="formModel.versionName" placeholder="如 2.1.0" :maxlength="40" />
      </NFormItem>
      <NFormItem label="版本码" path="versionCode">
        <NInputNumber v-model:value="formModel.versionCode" :disabled="!!row" :min="1" :max="2147483647"
          :precision="0" :show-button="false" placeholder="平台内递增" />
      </NFormItem>
      <NFormItem label="最低支持版本码" path="minimumVersionCode">
        <NInputNumber v-model:value="formModel.minimumVersionCode" :min="1" :max="2147483647" :precision="0" />
      </NFormItem>
    </div>
    <NAlert v-if="forced" class="notice" type="warning">
      上架成为当前发行版后，版本码低于 {{ formModel.minimumVersionCode }} 的客户端将被要求更新。
    </NAlert>
    <NFormItem label="分发方式" :show-feedback="false">
      <NRadioGroup v-model:value="formModel.delivery" size="small">
        <NRadioButton v-for="item in methods" :key="item.value" :value="item.value">{{ item.label }}</NRadioButton>
      </NRadioGroup>
    </NFormItem>
    <NFormItem v-if="formModel.delivery === 'LINK'" path="downloadUrl" :show-label="false" class="target">
      <NInput v-model:value="formModel.downloadUrl" :maxlength="2048" placeholder="https:// 商店或软件下载地址" />
    </NFormItem>
    <NFormItem v-else-if="formModel.delivery === 'FILE'" path="file" :show-label="false" class="target">
      <label class="file-picker">
        <input type="file" :accept="platform.accept" @change="selectFile" />
        <strong>{{ formModel.file?.name ?? '点击选择安装文件' }}</strong>
        <NText depth="3">{{ formModel.file ? formatFileSize(formModel.file.size) : platform.accept + ' · 最大 200 MiB' }}</NText>
      </label>
    </NFormItem>
    <p v-else>{{ row?.fileName }}</p>
    <NFormItem path="releaseNotes" label="更新说明">
      <NInput v-model:value="formModel.releaseNotes" type="textarea" placeholder="告诉用户这次更新带来了哪些变化"
        :autosize="{ minRows: 4, maxRows: 8 }" :maxlength="2000" show-count />
    </NFormItem>
  </NForm>
</template>

<style scoped>
.versions { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; }
.versions :deep(.n-input-number) { width: 100%; }
.notice { margin-bottom: 14px; }
.target { margin-top: 12px; }
.file-picker { display: grid; position: relative; gap: 6px; width: 100%; padding: 18px; border: 1px dashed currentColor; border-radius: 8px; cursor: pointer; text-align: center; overflow-wrap: anywhere; }
.file-picker input { opacity: 0; position: absolute; inset: 0; width: 100%; cursor: pointer; }
.file-picker:focus-within { outline: 2px solid currentColor; }
@media (max-width: 560px) { .versions { grid-template-columns: 1fr; gap: 0; } }
</style>
