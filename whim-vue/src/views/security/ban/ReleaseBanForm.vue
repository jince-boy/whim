<script setup lang="ts">
import { useReleaseBanForm } from './hooks/useReleaseBanForm'
import { releaseRules } from './hooks/rule'
const props = defineProps<{ id: string | number }>()
const { formRef, formModel } = useReleaseBanForm(props.id)
defineExpose({ formRef, formModel })
</script>
<template>
  <n-form ref="formRef" :model="formModel" :rules="releaseRules" label-placement="top">
    <n-form-item label="解封原因" path="releaseReason"><n-input v-model:value="formModel.releaseReason" type="textarea" :maxlength="255" show-count /></n-form-item>
  </n-form>
</template>
