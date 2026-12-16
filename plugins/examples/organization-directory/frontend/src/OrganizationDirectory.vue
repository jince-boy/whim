<script setup lang="ts">
import { NFormItemGi, NInput } from 'naive-ui'
import { DataTable } from '@whim/plugin-sdk'
import { useOrganizationDirectory } from './hooks/useOrganizationDirectory'
import PersonalNotes from './notes/index.vue'

const { registerTable, searchModel, showNotes } = useOrganizationDirectory()
</script>

<template>
  <div class="directory">
    <DataTable @register="registerTable">
      <template #search>
        <NFormItemGi label="部门名称" path="name">
          <NInput v-model:value="searchModel.name" placeholder="输入部门名称" clearable />
        </NFormItemGi>
      </template>
    </DataTable>
    <PersonalNotes v-if="showNotes" />
  </div>
</template>

<style scoped>
.directory {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 16px;
}
</style>
