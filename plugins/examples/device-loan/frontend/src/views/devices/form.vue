<script setup lang="ts">
import { ref, useTemplateRef } from 'vue'
import {
  NForm,
  NFormItem,
  NInput,
  NTreeSelect,
  type FormInst,
  type TreeSelectOption,
} from 'naive-ui'
import { deviceRules } from './hooks/rule'
import type { DeviceForm } from './hooks/types'

defineProps<{ departments: TreeSelectOption[] }>()
const formRef = useTemplateRef<FormInst>('formRef')
const formModel = ref<DeviceForm>({ assetCode: '', name: '', deptId: null })
defineExpose({ formRef, formModel })
</script>

<template>
  <div>
    <n-form ref="formRef" :model="formModel" :rules="deviceRules" label-placement="top">
      <n-form-item label="资产编号" path="assetCode">
        <n-input v-model:value="formModel.assetCode" maxlength="64" placeholder="请输入资产编号" />
      </n-form-item>
      <n-form-item label="设备名称" path="name">
        <n-input v-model:value="formModel.name" maxlength="100" placeholder="请输入设备名称" />
      </n-form-item>
      <n-form-item label="所属部门" path="deptId">
        <n-tree-select
          v-model:value="formModel.deptId"
          :options="departments"
          filterable
          placeholder="请选择所属部门"
        />
      </n-form-item>
    </n-form>
  </div>
</template>
