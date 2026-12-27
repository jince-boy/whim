<script setup lang="ts">
defineProps<{ frameSrc?: string; frameTitle?: string }>()
</script>

<template>
  <div class="iframe-page">
    <iframe
      v-if="frameSrc"
      :src="frameSrc"
      :title="frameTitle"
      referrerpolicy="no-referrer"
      sandbox="allow-forms allow-scripts allow-same-origin allow-downloads allow-modals"
    />
    <n-empty v-else description="内嵌地址无效，请在菜单管理中检查配置" />
  </div>
</template>

<style scoped lang="scss">
.iframe-page {
  position: absolute;
  inset: 10px;
  display: grid;
  place-items: center;
}

iframe {
  width: 100%;
  height: 100%;
  border: 0;
}
</style>
