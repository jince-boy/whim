<script setup lang="ts">
import { NForm, NFormItem, NInput } from 'naive-ui'
import { useNoteForm } from './hooks/useNoteForm'
import type { Note } from './hooks/types'

const props = defineProps<{ note?: Note }>()
const { formRef, formModel, rules } = useNoteForm(props.note)
defineExpose({ formRef, formModel })
</script>

<template>
  <NForm ref="formRef" :model="formModel" :rules="rules" label-placement="top">
    <NFormItem label="标题" path="title">
      <NInput v-model:value="formModel.title" :maxlength="128" placeholder="输入标题" />
    </NFormItem>
    <NFormItem label="内容" path="value">
      <NInput v-model:value="formModel.value" type="textarea" :rows="5" :maxlength="2000"
        placeholder="输入仅自己可见的备忘内容" show-count />
    </NFormItem>
  </NForm>
</template>
