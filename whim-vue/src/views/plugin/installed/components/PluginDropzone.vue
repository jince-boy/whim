<script setup lang="ts">
import type { UploadFileInfo } from 'naive-ui'
import { message } from '@/plugins'
import AppIcon from '@/components/appIcon/AppIcon.vue'

const props = defineProps<{ tile?: boolean }>()
const emit = defineEmits<{ select: [file: File] }>()

/** 文件只进入本地预览，确认安装时由业务接口统一提交。 */
function selectPackage({ file }: { file: UploadFileInfo }) {
  if (file.file) emit('select', file.file)
  return false
}

/** 拖入类型不匹配时，上传组件会跳过选择回调，需要单独提示。 */
function checkDroppedPackage(event: DragEvent) {
  const file = event.dataTransfer?.files[0]
  if (file && !/\.zip$/i.test(file.name) && file.type !== 'application/zip') {
    message.warning('请拖入 ZIP 格式的插件包')
  }
}
</script>

<template>
  <n-upload
    :default-upload="false"
    :show-file-list="false"
    trigger-style="height: 100%"
    accept=".zip,application/zip"
    :input-props="{ 'aria-label': '选择插件包' }"
    @before-upload="selectPackage"
  >
    <n-upload-dragger class="dropzone" :class="{ tile: props.tile }" @drop="checkDroppedPackage">
      <div class="drop-inner">
        <div class="upload-icon"><AppIcon name="cloud-upload" :size="28" /></div>
        <div>
          <div class="drop-title">拖放插件包到此处，或<n-button text type="primary">点击选择</n-button></div>
          <n-text depth="3">ZIP 格式 · 最大 64 MiB</n-text>
        </div>
      </div>
    </n-upload-dragger>
  </n-upload>
</template>

<style scoped>
.dropzone {
  display: grid;
  place-items: center;
  height: 100%;
  box-sizing: border-box;
  border-radius: 10px;
  padding: 0;
}

.drop-inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 28px 12px;
}

.tile {
  background-image: radial-gradient(circle, color-mix(in srgb, var(--primary-color) 14%, transparent) 1px, transparent 1px);
  background-size: 16px 16px;
}

.tile .drop-inner {
  width: 100%;
  height: 100%;
  padding: 14px 10px;
  gap: 8px;
  box-sizing: border-box;
  background: radial-gradient(ellipse at center, var(--card-color) 18%, transparent 80%);
}

.tile .upload-icon {
  padding: 8px;
  border-radius: 12px;
}

.upload-icon {
  display: grid;
  place-items: center;
  padding: 14px;
  color: var(--primary-color);
  background: color-mix(in srgb, var(--primary-color) 10%, var(--card-color));
  border-radius: 18px;
  transition: transform .2s;
}

@media (prefers-reduced-motion: no-preference) {
  .dropzone:hover .upload-icon {
    transform: translateY(-3px);
  }
}

.drop-title {
  margin-bottom: 4px;
}
</style>
