<script setup lang="ts">
import { ref } from 'vue'
import { withBase } from 'vitepress'

const examples = [
  { type: 'SLIDER', file: 'slider', name: '滑块拼图', instruction: '向右拖动滑块，把拼图块移到缺口处。' },
  { type: 'ROTATE', file: 'rotate', name: '旋转对齐', instruction: '拖动滑块转动圆盘，让圆盘内外的山脊连起来。' },
  { type: 'CONCAT', file: 'concat', name: '滑动还原', instruction: '向右移动下半幅图，让上下两幅图的边缘衔接。' },
  { type: 'WORD_CLICK', file: 'word-click', name: '文字点选', instruction: '从左到右读提示图，在背景里依次点选相应的汉字。' },
  { type: 'ICON_CLICK', file: 'icon-click', name: '图标点选', instruction: '按提示图的顺序，在背景里依次点选对应的图标。' },
]
const selected = ref(examples[0])
const offset = ref(0)
// 保持示意图的坐标与原图一致，滑轨行程为画布宽度减去滑块宽度。
const travel = 340 - 56
const images = withBase('/captcha/')
</script>

<template>
  <div class="captcha-examples">
    <div class="types" role="group" aria-label="选择验证码题型">
      <button
        v-for="example in examples" :key="example.type" type="button"
        :aria-pressed="selected.type === example.type"
        @click="selected = example; offset = 0"
      >{{ example.name }}</button>
    </div>
    <figure>
      <figcaption aria-live="polite">
        <code>{{ selected.type }}</code>
        <span>{{ selected.instruction }}</span>
        <img v-if="selected.type.endsWith('_CLICK')" :src="images + selected.file + '-prompt.png'" alt="点选顺序提示图" width="120" height="40">
        <span v-else class="distance" aria-live="off">滑块偏移 {{ offset }} px</span>
      </figcaption>
      <div class="preview">
        <svg viewBox="0 0 340 180" role="img" :aria-label="selected.name + '题型示例'">
          <image :href="images + selected.file + '-background.png'" width="340" :height="selected.type === 'CONCAT' ? 90 : 180" />
          <image v-if="selected.type === 'SLIDER'" :href="images + 'slider-piece.png'" :x="offset" width="56" height="180" />
          <image v-else-if="selected.type === 'ROTATE'" :href="images + 'rotate-piece.png'" x="80" width="180" height="180"
            :transform="`rotate(${offset / travel * 360} 170 90)`" />
          <g v-else-if="selected.type === 'CONCAT'" :transform="`translate(${offset / travel * 340} 90)`">
            <image :href="images + 'concat-piece.png'" x="-340" width="340" height="90" />
            <image :href="images + 'concat-piece.png'" width="340" height="90" />
          </g>
        </svg>
        <input v-if="!selected.type.endsWith('_CLICK')" v-model.number="offset" type="range" min="0" :max="travel"
          :aria-label="selected.name + '滑块偏移量（像素）'">
      </div>
    </figure>
  </div>
</template>

<style scoped>
.types {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  border-bottom: 1px solid var(--vp-c-divider);
}
.types button {
  padding: 6px 10px;
  border-bottom: 2px solid transparent;
  color: var(--vp-c-text-2);
  font-size: 14px;
}
.types button:hover, .types button[aria-pressed="true"] {
  color: var(--vp-c-brand-1);
  border-color: currentColor;
}
.types button:focus-visible, input:focus-visible {
  outline: 2px solid var(--vp-c-brand-1);
  outline-offset: 2px;
}
figure {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 18px;
  margin: 20px 0;
}
figcaption {
  flex: 1 1 180px;
  display: grid;
  justify-items: start;
  gap: 10px;
  font-size: 15px;
}
.distance {
  font-size: 14px;
  font-variant-numeric: tabular-nums;
  color: var(--vp-c-text-2);
}
.preview {
  width: min(100%, 340px);
}
svg {
  display: block;
  overflow: hidden;
  width: 100%;
  border-radius: 8px;
}
input {
  display: block;
  width: 100%;
  margin-top: 8px;
  height: 28px;
  accent-color: var(--vp-c-brand-1);
  cursor: pointer;
}
</style>
