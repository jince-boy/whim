<script setup lang="ts">
import { DataTable } from '@whim/plugin-sdk'
import { useOrganizationDirectory } from './hooks/useOrganizationDirectory'

const { registerTable } = useOrganizationDirectory()
</script>

<template>
  <div>
    <DataTable @register="registerTable" />
  </div>
</template>
