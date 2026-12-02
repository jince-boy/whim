<script setup lang="ts">
import type { FormProps } from './hooks/types'
import type { UploadFileInfo } from 'naive-ui'
import { usePluginForm } from './hooks/usePluginForm'

const props = defineProps<FormProps>()
const { formRef, formModel, fields, allowed, rule, textValue, numberValue } = usePluginForm(props)
defineExpose({ formRef, formModel })
</script>

<template>
  <n-form ref="formRef" :model="formModel" label-placement="top">
    <n-form-item v-for="field in fields" :key="field.key" :path="field.key" :label="field.label"
      :required="field.required" :rule="rule(field)">
      <n-input-number v-if="field.kind === 'integer'" :value="numberValue(field.key)"
        :min="field.min" :precision="0" :disabled="!!row && field.lockedOnEdit" style="width: 100%"
        @update:value="(value: number | null) => formModel[field.key] = value" />
      <n-select v-else-if="field.kind === 'select'" :value="textValue(field.key) ?? numberValue(field.key)"
        :options="field.options?.filter(allowed)" :disabled="!!row && field.lockedOnEdit"
        @update:value="(value: string | number) => formModel[field.key] = value" />
      <n-upload v-else-if="field.kind === 'file'" :default-upload="false" :max="1" :accept="field.acceptByFilter?.[filterValue]"
        @update:file-list="(files: UploadFileInfo[]) => formModel[field.key] = files[0]?.file ?? null">
        <n-button>选择文件</n-button>
      </n-upload>
      <n-input v-else :type="field.kind === 'textarea' ? 'textarea' : 'text'" :maxlength="field.maxLength"
        :disabled="!!row && field.lockedOnEdit" :value="textValue(field.key)"
        @update:value="(value: string) => formModel[field.key] = value" />
    </n-form-item>
  </n-form>
</template>
