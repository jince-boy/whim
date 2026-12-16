<script setup lang="ts">
import { formatFileSize } from '@/views/system/file/utils'
import type { CollectionFormProps } from './hooks/types'
import { useCollectionForm } from './hooks/useCollectionForm'

const props = defineProps<CollectionFormProps>()
const { formRef, fields, extensions, formModel, rules, selectFile } = useCollectionForm(props)
defineExpose({ formRef, formModel })
</script>

<template>
  <n-form ref="formRef" :model="formModel" :rules="rules" label-placement="top">
    <div class="fields">
      <n-form-item v-for="[key, field] in fields" :key="key" :label="field.title" :path="'values.' + key"
        :class="{ wide: field.multiline }">
        <n-input-number v-if="field.type === 'integer'" :value="(formModel.values[key] as number | null)"
          :disabled="!!row && field.immutable" :min="field.min" :max="field.max" :precision="0" :show-button="false"
          @update:value="formModel.values[key] = $event" />
        <n-input v-else :value="formModel.values[key] as string" :disabled="!!row && field.immutable"
          :type="field.multiline ? 'textarea' : 'text'" :maxlength="field.maxLength" :show-count="field.multiline"
          :autosize="field.multiline ? { minRows: 4, maxRows: 8 } : false" @update:value="formModel.values[key] = $event" />
      </n-form-item>
    </div>
    <n-form-item v-if="action.acceptFile" label="附件" path="file">
      <label class="file-picker">
        <input type="file" :accept="extensions.join(',')" @change="selectFile" />
        <strong>{{ formModel.file?.name || (action.optionalFile ? '点击更换文件，留空保留原附件' : '点击选择文件') }}</strong>
        <n-text depth="3">{{ formModel.file ? formatFileSize(formModel.file.size) : extensions.join('、') + ' · 最大 20 MiB' }}</n-text>
      </label>
    </n-form-item>
  </n-form>
</template>

<style scoped>
.fields { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; }
.wide { grid-column: 1 / -1; }
.fields :deep(.n-input-number) { width: 100%; }
.file-picker { display: grid; position: relative; gap: 6px; width: 100%; padding: 18px; border: 1px dashed currentColor; border-radius: 8px; cursor: pointer; text-align: center; overflow-wrap: anywhere; }
.file-picker input { opacity: 0; position: absolute; inset: 0; width: 100%; height: 100%; cursor: pointer; }
.file-picker:focus-within { outline: 2px solid currentColor; }
@media (max-width: 560px) { .fields { grid-template-columns: 1fr; gap: 0; } }
</style>
