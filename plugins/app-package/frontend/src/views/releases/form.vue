<script setup lang="ts">
import { PluginAction, PluginField, PluginForm } from '@whim/plugin-sdk'
import { operations, states } from './hooks/api'
</script>

<template>
  <PluginAction :operation="operations.create" title="新增版本" intent="create" />
  <PluginAction :operation="operations.edit" title="编辑草稿" intent="edit" :statuses="[states.draft]" />
  <PluginForm :operations="[operations.create, operations.edit]">
    <PluginField name="versionName" />
    <PluginField name="versionCode" immutable />
    <PluginField name="minimumVersionCode" />
    <PluginField name="releaseNotes" multiline />
  </PluginForm>
</template>
