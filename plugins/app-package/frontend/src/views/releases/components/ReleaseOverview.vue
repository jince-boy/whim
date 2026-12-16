<script setup lang="ts">
import { PluginMetric } from '@whim/plugin-sdk'
</script>

<template>
  <PluginMetric field="published" title="已上架" />
  <PluginMetric field="drafts" title="草稿" />
  <PluginMetric field="withdrawn" title="已下架" />
</template>
