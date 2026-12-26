import { computed, reactive, ref, useTemplateRef } from 'vue'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import type { CaptchaAnswer, CaptchaPoint, CaptchaProps } from './types'

/** 每张新图由父级按编号重新挂载，只保留当前手势的原图坐标。 */
export function useBehaviorCaptcha(
  props: Readonly<CaptchaProps>,
  submit: (answer: CaptchaAnswer) => void,
) {
  const { createIcon } = useIcon()
  const refreshIcon = createIcon('refresh-cw')
  const moveIcon = createIcon('chevrons-right')
  const rail = useTemplateRef<HTMLDivElement>('rail')
  const loaded = ref(0)
  const failed = ref(false)
  const disabled = computed(() => props.busy || props.expired || failed.value || loaded.value < 2)
  const { id, width, height, type } = props.puzzle
  const pieceWidth = props.puzzle.pieceWidth ?? 0
  const clickCount = props.puzzle.clickCount ?? 0
  const instruction = {
    SLIDER: '拖动滑块，将拼图移到缺口',
    ROTATE: '拖动滑块，旋转圆盘对齐背景',
    CONCAT: '拖动滑块，拼合上下两幅图',
    WORD_CLICK: '依次点击图中的汉字',
    ICON_CLICK: '依次点击图中的图标',
  }[type]
  const maximum = width - pieceWidth
  const position = ref(0)
  const geometry = computed(() => ({
    '--ratio': width + ' / ' + height,
    '--rotation': (position.value / maximum) * 360 + 'deg',
    '--shift': (position.value / maximum) * 100 + '%',
    '--size': (pieceWidth / width) * 100 + '%',
    '--left': (position.value / width) * 100 + '%',
  }))
  const dragging = ref(false)
  const notice = ref('')
  let pointer: number | undefined
  let origin = 0
  let startedAt = 0
  let track: CaptchaAnswer['track'] = []

  /** 取消手势时不向服务端提交未完成的轨迹。 */
  function reset() {
    pointer = undefined
    dragging.value = false
    position.value = 0
    track = []
    notice.value = ''
  }

  /** 拖动和键盘使用同一坐标系，长时间微调时抽稀中间点，保留起点及松手位置。 */
  function sample(offset: number) {
    position.value = Math.max(0, Math.min(maximum, Math.round(offset)))
    if (track.length >= 96) track = track.filter((_, index) => index % 2 === 0)
    track.push({ x: position.value, time: Math.floor(performance.now() - startedAt) })
  }

  function begin() {
    reset()
    startedAt = performance.now()
    track.push({ x: 0, time: 0 })
  }

  function finish() {
    if (!track.some((point) => point.time > 0 && point.x > 0 && point.x < position.value)) {
      reset()
      notice.value = '请按住滑块，向右拖动后松开'
      return
    }
    submit({ id, track })
  }

  function startDrag(event: PointerEvent) {
    if (disabled.value || pointer !== undefined || !event.isPrimary || event.button !== 0) return
    const handle = event.currentTarget as HTMLElement
    handle.setPointerCapture(event.pointerId)
    begin()
    pointer = event.pointerId
    origin = event.clientX
    dragging.value = true
  }

  function moveDrag(event: PointerEvent) {
    if (event.pointerId !== pointer || !rail.value?.clientWidth) return
    sample(((event.clientX - origin) * width) / rail.value.clientWidth)
  }

  function endDrag(event: PointerEvent) {
    if (event.pointerId !== pointer) return
    if (disabled.value) return reset()
    moveDrag(event)
    pointer = undefined
    dragging.value = false
    finish()
  }

  function cancelDrag(event: PointerEvent) {
    if (event.pointerId === pointer) reset()
  }

  function moveByKeyboard(event: KeyboardEvent) {
    if (disabled.value || dragging.value) return
    if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
      event.preventDefault()
      if (!track.length) begin()
      const step = event.shiftKey ? 10 : 1
      sample(position.value + (event.key === 'ArrowRight' ? step : -step))
    } else if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      if (!track.length || event.repeat) return
      sample(position.value)
      finish()
    }
  }

  // 同一张图只使用一种手势，点选和拖动共用图片尺寸、计时起点及提交入口。
  const points = ref<Required<CaptchaPoint>[]>([])
  const cursor = reactive({ x: width / 2, y: height / 2 })
  const keyboard = ref(false)
  const complete = computed(() => points.value.length === clickCount)

  /** 按原图坐标定位点选标记和键盘光标。 */
  function location(point: { x: number; y: number }) {
    return { left: (point.x / width) * 100 + '%', top: (point.y / height) * 100 + '%' }
  }

  function selectPoint(x: number, y: number) {
    if (disabled.value || complete.value) return
    const now = performance.now()
    if (!points.value.length) startedAt = now
    const time = Math.floor(now - startedAt)
    if (time <= (points.value.at(-1)?.time ?? -1)) return
    points.value.push({ x, y, time })
  }

  function selectByPointer(event: MouseEvent) {
    if (!clickCount || !event.detail) return
    keyboard.value = false
    const rect = (event.currentTarget as HTMLElement).getBoundingClientRect()
    const x = Math.floor(((event.clientX - rect.left) * width) / rect.width)
    const y = Math.floor(((event.clientY - rect.top) * height) / rect.height)
    if (x >= 0 && x < width && y >= 0 && y < height) selectPoint(x, y)
  }

  function selectByKeyboard(event: KeyboardEvent) {
    if (!clickCount || disabled.value) return
    const step = event.shiftKey ? 20 : 4
    switch (event.key) {
      case 'ArrowLeft':
        cursor.x = Math.max(0, cursor.x - step)
        break
      case 'ArrowRight':
        cursor.x = Math.min(width - 1, cursor.x + step)
        break
      case 'ArrowUp':
        cursor.y = Math.max(0, cursor.y - step)
        break
      case 'ArrowDown':
        cursor.y = Math.min(height - 1, cursor.y + step)
        break
      case 'Backspace':
        points.value.pop()
        break
      case ' ':
      case 'Enter':
        if (!event.repeat) selectPoint(cursor.x, cursor.y)
        break
      default:
        return
    }
    keyboard.value = true
    event.preventDefault()
  }

  function confirmPoints() {
    if (!disabled.value && complete.value) submit({ id, track: points.value.slice() })
  }

  return {
    points,
    cursor,
    keyboard,
    complete,
    location,
    selectByPointer,
    selectByKeyboard,
    confirmPoints,
    instruction,
    clickCount,
    refreshIcon,
    moveIcon,
    loaded,
    failed,
    disabled,
    maximum,
    position,
    geometry,
    dragging,
    notice,
    startDrag,
    moveDrag,
    endDrag,
    cancelDrag,
    moveByKeyboard,
  }
}
