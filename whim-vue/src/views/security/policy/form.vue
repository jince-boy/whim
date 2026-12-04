<script setup lang="ts">
import type { SecurityPolicyUpdate, SecurityRule } from './hooks/types'
import { useSecurityPolicyForm } from './hooks/useSecurityPolicyForm'
import { policyRules } from './hooks/rule'

const props = defineProps<{ ruleCode: SecurityRule; initialModel: SecurityPolicyUpdate }>()
const { formRef, formModel, definition, actionOptions, statusOptions, thresholdHint, timed } =
  useSecurityPolicyForm(props.ruleCode, props.initialModel)
defineExpose({ formRef, formModel })
</script>

<template>
  <n-form
    ref="formRef"
    :model="formModel"
    :rules="policyRules"
    label-placement="top"
    require-mark-placement="left"
    @submit.prevent
  >
    <n-grid cols="1 480:2" :x-gap="16" item-responsive>
      <n-form-item-gi :label="`统计窗口（每个${definition.target}）`" path="windowMinutes">
        <n-input-number v-model:value="formModel.windowMinutes" :min="1" :max="1440" style="width: 100%">
          <template #suffix>分钟</template>
        </n-input-number>
      </n-form-item-gi>
      <n-form-item-gi :label="`${definition.thresholdLabel}（${thresholdHint}）`" path="triggerCount">
        <n-input-number v-model:value="formModel.triggerCount" :min="1" :max="99999" style="width: 100%" />
      </n-form-item-gi>
      <n-form-item-gi label="处置方式" :span="timed && formModel.actionType !== 'LIMIT' ? 1 : '1 480:2'" path="actionType">
        <n-select v-model:value="formModel.actionType" :options="actionOptions" />
      </n-form-item-gi>
      <n-form-item-gi v-if="timed" label="处置时长" path="durationMinutes">
        <n-input-number v-model:value="formModel.durationMinutes" :min="1" :max="1440" style="width: 100%">
          <template #suffix>分钟</template>
        </n-input-number>
      </n-form-item-gi>
      <n-form-item-gi v-if="formModel.actionType === 'LIMIT'" label="请求配额" path="ratePerMinute">
        <n-input-number v-model:value="formModel.ratePerMinute" :min="1" :max="99999" style="width: 100%">
          <template #suffix>次/分钟</template>
        </n-input-number>
      </n-form-item-gi>
      <n-form-item-gi label="策略状态">
        <n-radio-group v-model:value="formModel.enabled" aria-label="策略状态">
          <n-space>
            <n-radio v-for="item in statusOptions" :key="item.value" :value="item.value === '0'">{{ item.label }}</n-radio>
          </n-space>
        </n-radio-group>
      </n-form-item-gi>
      <n-form-item-gi label="命中时通知已启用的超级管理员">
        <n-radio-group v-model:value="formModel.notifyAdmin">
          <n-space>
            <n-radio v-for="item in statusOptions" :key="item.value" :value="item.value === '0'">{{ item.label }}</n-radio>
          </n-space>
        </n-radio-group>
      </n-form-item-gi>
    </n-grid>
  </n-form>
</template>
