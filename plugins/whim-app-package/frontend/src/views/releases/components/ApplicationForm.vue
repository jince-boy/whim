<script setup lang="ts">
import { NButton, NForm, NFormItem, NInput, NText } from 'naive-ui'
import { AppIcon } from '@whim/plugin-sdk'
import { copyText } from '../hooks/clipboard'
import type { Application } from '../hooks/types'
import { useApplicationForm } from '../hooks/useApplicationForm'

const props = defineProps<{ initialModel?: Application; applications: Application[] }>()
const emit = defineEmits<{ nameChange: [name: string]; confirm: [] }>()
const { formRef, formModel, rules, generateCode } = useApplicationForm(props.applications, props.initialModel)

/** 中文输入法选词和弹窗内的按钮回车均不触发表单提交。 */
function confirm(event: KeyboardEvent) {
  if (event.isComposing || !(event.target instanceof HTMLInputElement)) return
  event.preventDefault()
  emit('confirm')
}

defineExpose({ formRef, formModel })
</script>

<template>
  <NForm ref="formRef" class="application-form" label-placement="top" :model="formModel" :rules="rules"
    @submit.prevent @keydown.enter="confirm">
    <NFormItem label="应用名称" path="name">
      <NInput v-model:value="formModel.name" placeholder="例如 Whim 桌面端" :maxlength="60" show-count clearable
        :input-props="{ 'aria-label': '应用名称', autocomplete: 'off' }" @update:value="emit('nameChange', $event)" />
    </NFormItem>
    <NFormItem v-if="initialModel" label="应用标识" :show-feedback="false">
      <div class="code-row">
        <NInput :value="initialModel.appCode" readonly :input-props="{ 'aria-label': '应用标识' }">
          <template #prefix><AppIcon name="lock-keyhole" :size="15" /></template>
        </NInput>
        <NButton @click="copyText(initialModel.appCode)"><template #icon><AppIcon name="copy" /></template>复制</NButton>
      </div>
    </NFormItem>
    <NFormItem v-else ref="codeItem" label="应用标识" path="appCode">
      <div class="code-row">
        <NInput v-model:value="formModel.appCode" placeholder="例如 whim-desktop" :maxlength="32" clearable
          :input-props="{ 'aria-label': '应用标识', autocapitalize: 'none', spellcheck: false, autocomplete: 'off' }" />
        <NButton :disabled="!!formModel.appCode.trim()" @click="generateCode">自动生成</NButton>
      </div>
    </NFormItem>
    <NText depth="3" class="code-help" :class="{ editing: initialModel }">
      {{ initialModel ? '修改名称不影响客户端接入地址和已有版本。' : '以小写字母开头，最多 32 位，可含数字、短横线和下划线。客户端通过标识检查更新，创建后不可修改。' }}
    </NText>
  </NForm>
</template>

<style scoped>
.application-form { padding-top: 6px; }
.code-row { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: center; gap: 10px; width: 100%; }
.code-help { display: block; font-size: 13px; line-height: 1.65; }
.code-help.editing { margin-top: 8px; }
</style>
