<script setup lang="ts">
import { useThemeVars } from 'naive-ui'
import type { CaptchaAnswer, CaptchaProps } from './hooks/types'
import { useBehaviorCaptcha } from './hooks/useBehaviorCaptcha'

const props = defineProps<CaptchaProps>()
const emit = defineEmits<{ submit: [answer: CaptchaAnswer]; refresh: [] }>()
const theme = useThemeVars()
const {
  instruction, clickCount, refreshIcon, moveIcon, loaded, failed, disabled, maximum, position, geometry, dragging, notice,
  startDrag, moveDrag, endDrag, cancelDrag, moveByKeyboard,
  points, cursor, keyboard, complete, location, selectByPointer, selectByKeyboard, confirmPoints,
} = useBehaviorCaptcha(props, answer => emit('submit', answer))
</script>

<template>
  <div class="behavior-captcha" :style="geometry" :aria-busy="props.busy">
    <div class="instructions">
      <span>{{ instruction }}</span>
      <n-button text type="primary" :disabled="props.busy || dragging" @click="emit('refresh')">
        <template #icon><n-icon :component="refreshIcon" /></template>
        换一张
      </n-button>
    </div>
    <div v-if="props.puzzle.prompt" class="sequence">
      <img :src="props.puzzle.prompt" alt="从左至右的点选顺序" draggable="false" @load="loaded++" @error="failed = true" />
      <span aria-live="polite">已选 {{ points.length }} / {{ clickCount }}</span>
    </div>
    <div class="picture">
      <div
        v-if="clickCount" class="selection" role="button" :tabindex="disabled ? -1 : 0"
        :aria-disabled="disabled || complete" aria-label="方向键移动，空格选取，退格撤销"
        @click="selectByPointer" @keydown="selectByKeyboard" @blur="keyboard = false"
      >
        <img :src="props.puzzle.background" alt="请按上方顺序点选" draggable="false" @load="loaded++" @error="failed = true" />
        <span v-for="(point, index) in points" :key="index" class="marker" :style="location(point)">{{ index + 1 }}</span>
        <span v-if="keyboard && !complete" class="cursor" :style="location(cursor)" aria-hidden="true" />
      </div>
      <template v-else-if="props.puzzle.piece">
        <img :src="props.puzzle.background" :class="{ upper: props.puzzle.type === 'CONCAT' }" alt="背景图" draggable="false" @load="loaded++" @error="failed = true" />
        <div v-if="props.puzzle.type === 'CONCAT'" class="lower">
          <img :src="props.puzzle.piece" alt="下半幅图" draggable="false" @load="loaded++" @error="failed = true" />
          <img :src="props.puzzle.piece" alt="" draggable="false" aria-hidden="true" />
        </div>
        <img
          v-else :class="props.puzzle.type === 'ROTATE' ? 'disk' : 'piece'"
          :src="props.puzzle.piece" alt="活动图层" draggable="false" @load="loaded++" @error="failed = true"
        />
      </template>
      <div v-if="props.expired && !props.busy" class="overlay" role="status">
        <n-button type="primary" @click="emit('refresh')">验证码已过期，点击刷新</n-button>
      </div>
      <div v-else-if="failed" class="overlay" role="alert">图片加载失败，请换一张</div>
      <div v-else-if="loaded < 2 || props.busy" class="overlay"><n-spin size="small" /></div>
    </div>
    <n-flex v-if="clickCount" class="controls" :size="10">
      <n-button :disabled="disabled || !points.length" @click="points.pop()">撤销上一步</n-button>
      <n-button type="primary" class="confirm" :disabled="disabled || !complete" @click="confirmPoints">确认验证</n-button>
    </n-flex>
    <div v-else ref="rail" class="rail" :class="{ dragging, disabled }">
      <span v-if="!position" class="prompt" aria-hidden="true">向右拖动滑块</span>
      <div
        class="handle" role="slider" :aria-label="instruction" :aria-disabled="disabled"
        :aria-valuemin="0" :aria-valuemax="maximum" :aria-valuenow="position"
        :tabindex="disabled ? -1 : 0"
        @pointerdown="startDrag" @pointermove="moveDrag" @pointerup="endDrag"
        @pointercancel="cancelDrag" @lostpointercapture="cancelDrag" @keydown="moveByKeyboard"
      >
        <n-icon :size="22" :component="moveIcon" />
      </div>
    </div>
    <div v-if="clickCount" class="hint">也可用方向键移动，空格选取，退格撤销</div>
    <div v-else class="hint" aria-live="polite">{{ notice || '也可用 ← → 微调，按住 Shift 快移，回车确认' }}</div>
  </div>
</template>

<style scoped lang="scss">
.behavior-captcha {
  --accent: v-bind('theme.primaryColor');
  user-select: none;
}

.instructions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 6px;
  margin-bottom: 12px;
}

.picture {
  position: relative;
  overflow: hidden;
  aspect-ratio: var(--ratio);
  border-radius: 8px;
  background: v-bind('theme.actionColor');

  img {
    display: block;
    width: 100%;
    height: 100%;
    pointer-events: none;
  }

  .upper {
    height: 50%;
  }

  .lower {
    position: absolute;
    inset: 50% 0 0;
    transform: translateX(var(--shift));

    img + img {
      position: absolute;
      inset: 0 0 0 -100%;
    }
  }

  .disk {
    position: absolute;
    top: 0;
    left: 50%;
    width: auto;
    transform: translateX(-50%) rotate(var(--rotation));
  }

  .piece {
    position: absolute;
    top: 0;
    left: var(--left);
    width: var(--size);
    filter: drop-shadow(0 2px 3px rgb(0 0 0 / 35%));
  }
}

.sequence {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  color: v-bind('theme.textColor2');

  img {
    width: 120px;
    height: 40px;
    border-radius: 6px;
  }
}

.selection {
  position: absolute;
  inset: 0;
  cursor: crosshair;
  touch-action: manipulation;

  &[aria-disabled="true"] { cursor: default; }
  &:focus-visible { outline: 3px solid var(--accent); outline-offset: -3px; }
}

.marker, .cursor {
  position: absolute;
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: var(--accent);
  color: v-bind('theme.baseColor');
  font-weight: 600;
  box-shadow: 0 0 0 2px white, 0 2px 8px #0006;
  pointer-events: none;
}

.cursor {
  background: transparent;
  box-shadow: 0 0 0 2px white, 0 0 0 4px #162c45;
}

.controls {
  margin-top: 14px;

  .confirm { flex: 1; }
}

.overlay {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  background: color-mix(in srgb, v-bind('theme.cardColor') 85%, transparent);
}

.rail {
  position: relative;
  height: 44px;
  margin-top: 14px;
  border-radius: 8px;
  background: v-bind('theme.actionColor');
  box-shadow: inset 0 0 0 1px v-bind('theme.borderColor');

  &::before {
    position: absolute;
    inset: 0 auto 0 0;
    width: calc(var(--left) + var(--size) / 2);
    border-radius: 8px 0 0 8px;
    background: color-mix(in srgb, var(--accent) 16%, transparent);
    content: '';
  }
}

.prompt {
  position: absolute;
  inset: 0 0 0 var(--size);
  color: v-bind('theme.textColor2');
  text-align: center;
  line-height: 44px;
}

.handle {
  position: absolute;
  left: var(--left);
  display: grid;
  place-items: center;
  width: var(--size);
  height: 100%;
  border-radius: 8px;
  background: var(--accent);
  color: v-bind('theme.baseColor');
  cursor: grab;
  touch-action: none;

  &:focus-visible {
    outline: 2px solid var(--accent);
    outline-offset: 2px;
  }
}

.dragging .handle {
  background: v-bind('theme.primaryColorPressed');
  cursor: grabbing;
}

.disabled .handle {
  opacity: 0.6;
  cursor: default;
}

.hint {
  margin-top: 10px;
  color: v-bind('theme.textColor3');
  font-size: 12px;
  text-align: center;
}
</style>
