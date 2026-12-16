<script setup lang="ts">
import { PluginAction, PluginCollection, PluginColumn, PluginDetail, PluginState } from '@whim/plugin-sdk'
import ReleaseOverview from './components/ReleaseOverview.vue'
import ReleaseForm from './form.vue'
import { operations, states } from './hooks/api'
</script>

<template>
  <PluginCollection :operation="operations.page" title="软件包管理"
    group-by="platform" initial-group="ANDROID" current-label="当前发行版">
    <ReleaseOverview />
    <PluginState :value="states.draft" title="草稿" />
    <PluginState :value="states.published" title="已上架" />
    <PluginState :value="states.withdrawn" title="已下架" />

    <PluginColumn field="versionName" title="版本名称" />
    <PluginColumn field="versionCode" title="版本码" />
    <PluginColumn field="minimumVersionCode" title="最低支持版本码" />
    <PluginColumn field="status" title="状态" />
    <PluginColumn field="fileName" title="安装文件" />
    <PluginColumn field="publishTime" title="首发时间 (UTC)" />
    <PluginDetail field="releaseNotes" title="更新说明" />

    <ReleaseForm />
    <PluginAction :operation="operations.publish" intent="publish" title="上架" :statuses="[states.draft, states.withdrawn]" />
    <PluginAction :operation="operations.withdraw" intent="withdraw" title="下架" :statuses="[states.published]" />
    <PluginAction :operation="operations.remove" intent="delete" title="删除" :statuses="[states.draft, states.withdrawn]" />
  </PluginCollection>
</template>
