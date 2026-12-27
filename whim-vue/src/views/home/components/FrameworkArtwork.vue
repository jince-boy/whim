<script setup lang="ts">
import { useId } from 'vue'
import SiteLogo from '@/components/siteLogo/SiteLogo.vue'

const id = useId()
</script>

<template>
  <div class="framework-art" aria-hidden="true">
    <svg viewBox="0 0 520 180" fill="none" stroke-linejoin="round" stroke-linecap="round">
      <defs>
        <pattern :id="id" width="56" height="28" patternUnits="userSpaceOnUse">
          <path d="M0 0 56 28M0 28 56 0" stroke="currentColor" stroke-opacity=".1" />
        </pattern>
      </defs>
      <rect width="520" height="180" :fill="`url(#${id})`" />
      <g stroke="currentColor" stroke-width="1.5">
        <path opacity=".48" d="m18 75 66 33 56-28 84 42m84-14 84-42 56 28 65-33M84 108l-53 26m329-52 98 49 67-33" />
        <path stroke-dasharray="3 5" d="m120 154 58-29 48 24m82-100 57-28 43 22" opacity=".52" />
        <g fill="var(--card-color)">
          <circle cx="84" cy="108" r="3.5" />
          <circle cx="392" cy="66" r="3.5" />
          <circle cx="458" cy="131" r="3.5" />
        </g>
      </g>
      <path d="m191 123 84-42 84 42-84 42Z" fill="currentColor" opacity=".12" />
      <path d="m191 111 84 42 84-42v9l-84 42-84-42Z" fill="currentColor" opacity=".62" />
      <path d="m191 111 84 42 84-42-84-42Z" fill="var(--card-color)" stroke="currentColor" />
      <path d="m191 91 84 42 84-42v9l-84 42-84-42Z" fill="currentColor" />
      <path d="m191 91 84 42 84-42-84-42Z" fill="var(--middle-layer)" stroke="currentColor" />
      <path d="m191 71 84 42 84-42v9l-84 42-84-42Z" fill="var(--edge)" stroke="currentColor" />
      <path d="m191 71 84 42 84-42-84-42Z" fill="var(--card-color)" stroke="currentColor" />
      <g stroke="currentColor" fill="var(--card-color)">
        <path d="m114 55 26-13 26 13v25l-26 13-26-13Z" />
        <path d="m388 109 22-11 22 11v21l-22 11-22-11Z" />
      </g>
      <path d="m114 55 26 13v25l-26-13Zm274 54 22 11v21l-22-11Z" fill="var(--edge)" />
      <path d="m166 55-26 13v25l26-13Zm266 54-22 11v21l22-11Z" fill="currentColor" opacity=".8" />
      <path d="m98 138 9-5 9 5-9 5Zm306-97 11-6 11 6-11 6ZM171 30l8-4 8 4-8 4Z" fill="currentColor" opacity=".62" />
    </svg>
    <SiteLogo class="platform-logo" />
  </div>
</template>

<style scoped>
.framework-art {
  --edge: color-mix(in srgb, var(--primary-color) 34%, var(--card-color));
  --middle-layer: color-mix(in srgb, var(--primary-color) 64%, var(--card-color));
  position: relative;
  width: min(40%, 520px);
  flex-shrink: 0;
  color: var(--primary-color);
  mask-image: linear-gradient(to right, transparent, black 18%, black 88%, transparent);
}

svg {
  display: block;
  width: 100%;
}

.platform-logo {
  position: absolute;
  left: 52.88%;
  top: 37%;
  width: 12.5%;
  height: 36%;
  transform: translate(-50%, -50%);
}
</style>
