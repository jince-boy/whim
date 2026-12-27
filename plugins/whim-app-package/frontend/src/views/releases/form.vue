<script setup lang="ts">
import {
  NForm, NFormItem, NInput, NInputNumber, NSelect, NRadioButton, NRadioGroup,
  NUpload, NUploadDragger, NText, NButton, NFlex,
} from 'naive-ui'
import { AppIcon } from '@whim/plugin-sdk'
import { platforms, channels, fileSize, type Release } from './hooks/types'
import { useReleaseForm } from './hooks/useReleaseForm'

const props = defineProps<{ initialModel?: Release; platform?: string; channel?: string }>()
const { formRef, formModel, rules, accept, selectFile, uploadHint, uploadLimit } =
  useReleaseForm(props.initialModel, props.platform, props.channel)
defineExpose({ formRef, formModel })
</script>

<template>
  <NForm ref="formRef" label-placement="top" :model="formModel" :rules="rules">
    <div class="pair">
      <NFormItem label="客户端平台">
        <NSelect v-model:value="formModel.platform" :options="platforms" :disabled="!!initialModel" />
      </NFormItem>
      <NFormItem label="发布渠道">
        <NSelect v-model:value="formModel.channel" :options="channels" :disabled="!!initialModel" />
      </NFormItem>
      <NFormItem label="版本名称" path="versionName">
        <NInput v-model:value="formModel.versionName" :maxlength="64" placeholder="例如 2.1.0" />
      </NFormItem>
      <NFormItem label="版本码" path="versionCode">
        <NInputNumber v-model:value="formModel.versionCode" :min="1" :max="2147483647" :precision="0"
          :disabled="!!initialModel" placeholder="同一渠道递增" />
      </NFormItem>
    </div>
    <NFormItem label="安装包来源">
      <NRadioGroup v-model:value="formModel.source">
        <NRadioButton value="local">上传文件</NRadioButton>
        <NRadioButton value="external">外部地址</NRadioButton>
      </NRadioGroup>
    </NFormItem>
    <NFormItem v-if="formModel.source === 'external'" label="公开下载地址" path="externalUrl">
      <NInput v-model:value="formModel.externalUrl" placeholder="https://" :maxlength="1024" />
    </NFormItem>
    <NFormItem v-else path="file" :show-label="false">
      <div class="source">
        <NUpload :accept="accept" :disabled="uploadLimit === 0" :default-upload="false" :show-file-list="false" @before-upload="selectFile">
          <NUploadDragger>
            <AppIcon name="cloud-upload" :size="25" />
            <div class="filename">{{ formModel.file?.name || initialModel?.fileName || (uploadLimit === 0 ? '无法上传文件' : '点击选择或拖入安装文件') }}</div>
            <NText depth="3" style="font-size: 12px">
              <template v-if="formModel.file">{{ fileSize(formModel.file.size) }} · </template>
              <template v-else-if="initialModel?.fileName">未替换时保留原文件 · </template>
              {{ uploadHint }} · {{ accept?.replaceAll(',', ' / ') }}
            </NText>
          </NUploadDragger>
        </NUpload>
        <NFlex v-if="formModel.file" justify="end">
          <NButton text type="primary" @click="formModel.file = undefined">取消选择</NButton>
        </NFlex>
      </div>
    </NFormItem>
    <div class="pair">
      <NFormItem label="最低支持版本码" path="minimumVersionCode">
        <NInputNumber v-model:value="formModel.minimumVersionCode" :min="0" :precision="0" />
      </NFormItem>
      <NFormItem label="发布比例" path="rollout">
        <NInputNumber v-model:value="formModel.rollout" :min="1" :max="100" :precision="0"><template #suffix>%</template></NInputNumber>
      </NFormItem>
    </div>
    <NText depth="3" class="hint">低于最低支持版本码时强制更新，填 0 表示可选更新。分批发布只对命中灰度分组的客户端生效。</NText>
    <NFormItem label="更新说明" path="releaseNotes">
      <NInput v-model:value="formModel.releaseNotes" type="textarea" :rows="4" :maxlength="2000"
        show-count placeholder="填写本次更新内容，客户端将直接展示此说明" />
    </NFormItem>
  </NForm>
</template>

<style scoped>
.pair { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
@media (max-width: 540px) {
  .pair { grid-template-columns: minmax(0, 1fr); }
}
.source, .pair :deep(.n-input-number) { width: 100%; }
.filename { font-weight: 500; margin: 5px 0; overflow-wrap: anywhere; }
.hint { display: block; margin: -8px 0 20px; font-size: 13px; }
</style>
