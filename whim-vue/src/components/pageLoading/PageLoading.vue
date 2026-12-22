<template>
  <div class="page-loading" role="status" aria-label="加载中">
    <n-spin :size="28" />
  </div>
</template>

<style scoped>
.page-loading {
  display: grid;
  place-items: center;
  min-height: clamp(144px, 20dvh, 200px);
}
</style>
