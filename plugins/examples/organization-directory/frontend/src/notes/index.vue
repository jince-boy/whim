<script setup lang="ts">
import { NButton, NFormItemGi, NInput } from 'naive-ui'
import { AppIcon, DataTable } from '@whim/plugin-sdk'
import { useNotes } from './hooks/useNotes'

const { registerTable, searchModel, canAdd, openNote } = useNotes()
</script>

<template>
  <div>
    <DataTable @register="registerTable">
      <template #search>
        <NFormItemGi label="标题" path="title">
          <NInput v-model:value="searchModel.title" placeholder="搜索个人备忘" :maxlength="128" clearable />
        </NFormItemGi>
      </template>
      <template #toolbarBefore>
        <NButton v-if="canAdd" type="primary" @click="openNote()">
          <template #icon><AppIcon name="plus" /></template>
          新增备忘
        </NButton>
      </template>
    </DataTable>
  </div>
</template>
