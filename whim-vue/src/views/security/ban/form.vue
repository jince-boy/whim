<script setup lang="ts">
import { useSecurityBanForm } from './hooks/useSecurityBanForm'
import { banRules } from './hooks/rule'
const { formRef, formModel } = useSecurityBanForm()
defineExpose({ formRef, formModel })
</script>
<template>
  <n-form ref="formRef" :model="formModel" :rules="banRules" label-placement="top">
    <n-form-item label="封禁 IP 或 CIDR 网段" path="address">
      <n-input v-model:value="formModel.address" placeholder="IPv4、IPv6 或 CIDR 网段" :maxlength="64" />
    </n-form-item>
    <n-form-item label="封禁期限">
      <n-radio-group v-model:value="formModel.permanent">
        <n-space>
          <n-radio :value="false">限时封禁</n-radio>
          <n-radio :value="true">永久封禁</n-radio>
        </n-space>
      </n-radio-group>
    </n-form-item>
    <n-form-item v-if="!formModel.permanent" label="有效时长（分钟）" path="durationMinutes">
      <n-input-number v-model:value="formModel.durationMinutes" :min="1" :max="43200" />
    </n-form-item>
    <n-form-item label="封禁原因" path="reason"><n-input v-model:value="formModel.reason" type="textarea" :maxlength="255" show-count /></n-form-item>
  </n-form>
</template>
