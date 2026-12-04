<script setup lang="ts">
import { onMounted, onUnmounted, useTemplateRef } from 'vue'
import daylight from './assets/daylight.webp'
import still from './assets/whim-atlas.webp'

const background = useTemplateRef<HTMLElement>('background')
let dispose: (() => void) | undefined

onMounted(() => {
  if (!background.value || CSS.supports('animation-timeline: scroll(root block)')) return
  const frame = background.value
  const root = document.scrollingElement ?? document.documentElement
  const motion = matchMedia('(prefers-reduced-motion: no-preference)')
  let stop: (() => void) | undefined

  // 缺少原生滚动时间线时，沿用同一组关键帧，仅在滚动事件后同步进度。
  function configure() {
    stop?.()
    if (!motion.matches) return
    const animations = frame.getAnimations({ subtree: true })
    let travel = 1
    let pending = 0
    let previous = -1
    function paint() {
      pending = 0
      const progress = Math.min(1, Math.max(0, window.scrollY / travel))
      if (progress === previous) return
      previous = progress
      for (const animation of animations) animation.currentTime = progress * 1000
    }
    function schedule() {
      if (!pending) pending = requestAnimationFrame(paint)
    }
    function measure() {
      travel = Math.max(1, root.scrollHeight - root.clientHeight)
      schedule()
    }
    const observer = new ResizeObserver(measure)
    observer.observe(document.body)
    observer.observe(document.documentElement)
    window.addEventListener('scroll', schedule, { passive: true })
    measure()
    stop = () => {
      observer.disconnect()
      window.removeEventListener('scroll', schedule)
      cancelAnimationFrame(pending)
    }
  }

  configure()
  motion.addEventListener('change', configure)
  dispose = () => {
    motion.removeEventListener('change', configure)
    stop?.()
  }
})
onUnmounted(() => dispose?.())
</script>

<template>
  <div ref="background" class="scene-frame" aria-hidden="true">
    <div class="panorama">
      <picture>
        <source media="(prefers-reduced-motion: reduce)" :srcset="still" />
        <img :src="daylight" alt="" width="2172" height="724" fetchpriority="high" />
      </picture>
      <div class="light-layer golden"></div>
      <div class="light-layer twilight"></div>
      <div class="horizon"><div class="sun"><span class="ember"></span></div></div>
    </div>
    <div class="reading-shade"></div>
  </div>
</template>

<style scoped>
.scene-frame {
  position: fixed;
  inset: 0;
  z-index: -1;
  overflow: hidden;
  container-type: size;
  background: #0c263d;
  pointer-events: none;
}

.panorama {
  --anchor: 92%;
  position: absolute;
  left: var(--anchor);
  top: 50%;
  width: max(100cqw, 300cqh);
  aspect-ratio: 3;
  transform: translate(calc(0% - var(--anchor)), -50%);
}

.panorama img, .light-layer { position: absolute; inset: 0; width: 100%; height: 100%; }
.light-layer { opacity: 0; background-size: 100% 100%; }
.reading-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(90deg, rgb(5 22 40 / 79%), rgb(5 22 40 / 53%) 36%, transparent 74%);
}

/* 局部裁剪使用原画山脊坐标，仅遮挡日轮经过的区域。 */
.horizon {
  position: absolute;
  left: calc(100% * 1540 / 2172);
  top: 0;
  width: calc(100% * 300 / 2172);
  height: calc(100% * 400 / 724);
  clip-path: polygon(
    0% 0%, 100% 0%, 100% 37%, 99.33% 37%, 91.33% 43.25%, 90.33% 42.5%,
    89.33% 43.25%, 86.33% 46%, 84.33% 49.25%, 83.33% 49.25%, 82.33% 49.25%, 81.33% 51%,
    80% 52%, 78.33% 51.75%, 75.67% 53.75%, 73.67% 53.5%, 71% 55.5%, 69.33% 55.75%,
    63.67% 55.5%, 61.33% 54.75%, 58% 57%, 56.67% 57.5%, 53% 60.5%, 51.33% 60.75%,
    49.67% 61.75%, 48% 62%, 47.33% 62.5%, 44.67% 62.5%, 43.67% 63.25%, 42.67% 63.25%,
    41% 64%, 39.67% 63.5%, 37% 63.5%, 35.33% 64.5%, 32.67% 65.25%, 30.67% 65%,
    29.67% 64.5%, 28.67% 64.5%, 28% 65%, 26.67% 65%, 26% 64.5%, 24.67% 64.25%,
    23% 65.25%, 21% 65.5%, 20% 66%, 14.67% 67.25%, 12% 67%, 10.67% 65.5%,
    4% 62.25%, 0% 62%
  );
}

.sun {
  position: absolute;
  left: 33%;
  top: 23%;
  width: 44%;
  aspect-ratio: 1;
  border-radius: 50%;
  background: linear-gradient(155deg, #ffc883, #e98144 84%);
  box-shadow: 0 0 22px 5px rgb(247 152 81 / 18%);
}
.ember { position: absolute; inset: 0; border-radius: inherit; background: #eb6537; opacity: 0; }

@keyframes wh-golden { 0% { opacity: 0; } 52%, 100% { opacity: 1; } }
@keyframes wh-dusk { 0%, 46% { opacity: 0; } 98%, 100% { opacity: 1; } }
@keyframes wh-ember { from { opacity: 0; } 66%, 100% { opacity: .65; } }
@keyframes wh-sun {
  from { transform: translate3d(0, 0, 0); }
  to { transform: translate3d(-16.67%, 154.55%, 0); }
}
@keyframes wh-shade { 0%, 6% { opacity: 1; } 38%, 100% { opacity: 0; } }

@media (prefers-reduced-motion: no-preference) {
  .golden { background-image: url('./assets/alpenglow.webp'); animation-name: wh-golden; }
  .twilight { background-image: url('./assets/blue-hour.webp'); animation-name: wh-dusk; }
  .sun { animation-name: wh-sun; }
  .ember { animation-name: wh-ember; }
  .reading-shade { animation-name: wh-shade; }
  .light-layer, .sun, .ember, .reading-shade {
    animation-duration: 1s;
    animation-timing-function: ease-in-out;
    animation-fill-mode: both;
    animation-play-state: paused;
  }
  @supports (animation-timeline: scroll(root block)) {
    .light-layer, .sun, .ember, .reading-shade {
      animation-duration: auto;
      animation-play-state: running;
      animation-timeline: scroll(root block);
    }
  }
}

@media (max-aspect-ratio: 1/1) {
  .panorama { --anchor: 80%; }
}
@media (max-width: 680px) and (orientation: portrait) {
  .reading-shade { background: linear-gradient(0deg, rgb(5 22 40 / 93%), rgb(5 22 40 / 61%) 36%, transparent 69%); }
}

@media (prefers-reduced-motion: reduce) {
  .horizon { display: none; }
}
</style>
