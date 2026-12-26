<script setup lang="ts">
import type { EventDetail, SecurityEvent } from '../hooks/types'

const props = defineProps<{ event: SecurityEvent; detail: EventDetail }>()
</script>

<template>
  <div class="event-detail">
    <section class="outcome">
      <div class="headline">
        <n-text strong>{{ props.detail.action.label }}</n-text>
        <n-text v-if="props.detail.action.duration" strong>{{ props.detail.action.duration }}</n-text>
        <n-tag :type="props.detail.status.listClass" size="small" :bordered="false">
          {{ props.detail.status.label }}
        </n-tag>
      </div>
      <n-text v-if="props.detail.action.supplement || props.detail.status.remaining" depth="2">
        {{ [props.detail.action.supplement, props.detail.status.remaining].filter(Boolean).join(' · ') }}
      </n-text>
      <n-text v-if="props.event.actionType === 'BLOCK'">
        封禁范围覆盖 <strong>{{ props.event.ipAddress }}</strong> 的所有账号和访客，包括页面、接口和静态资源。
      </n-text>
      <n-text v-else-if="props.event.actionType === 'COOLDOWN' && props.event.ruleCode === 'CAPTCHA_FAILURE'">
        暂停向 {{ props.event.ipAddress }} 签发验证码，同时拦截该来源的密码登录请求。
      </n-text>
      <n-text v-else-if="props.event.actionType === 'COOLDOWN'">
        暂停账号 <strong>{{ props.event.username || '（未记录）' }}</strong> 的登录验证，更换来源 IP 仍受限制。
      </n-text>
      <n-text v-else-if="props.event.actionType === 'REJECT'">
        {{ props.detail.subject }} 超出配额的请求会被拒绝，当前统计窗口结束后重新计数。
      </n-text>
      <n-text v-else-if="props.event.actionType === 'LIMIT'">
        对{{ props.detail.subject }} 按分钟分配请求配额。配额用完后，需等待下一轮配额恢复。
      </n-text>
      <n-text v-else-if="props.event.actionType === 'LOG'">本次命中只记入安全事件，未施加访问限制。</n-text>
      <n-text v-if="props.event.restrictionStatus === 'INACTIVE'" depth="3">
        处置已提前失效，未记录具体结束时间。
      </n-text>
      <n-text v-if="props.event.restrictionStatus === 'UNKNOWN'" depth="3">
        当前无法确认这次处置是否仍然生效。
      </n-text>
    </section>

    <dl v-if="props.event.actionType !== 'LOG'" class="time-grid">
      <div>
        <dt>生效时间</dt>
        <dd>{{ props.event.restrictionStartedAt ?? '未记录' }}</dd>
      </div>
      <div>
        <dt>原定到期时间</dt>
        <dd>{{ props.event.restrictionExpiresAt ?? '未记录' }}</dd>
      </div>
      <div v-if="props.event.releasedAt">
        <dt>实际解封时间</dt>
        <dd>{{ props.event.releasedAt }}</dd>
      </div>
    </dl>

    <n-divider />
    <n-text strong>触发原因</n-text>
    <p>{{ props.detail.condition }}</p>
    <dl class="facts">
      <div>
        <dt>命中策略</dt>
        <dd>{{ props.event.ruleName }}</dd>
      </div>
      <div>
        <dt>累计命中</dt>
        <dd>{{ props.event.hitCount }} 次</dd>
      </div>
      <div>
        <dt>首次来源 IP</dt>
        <dd>{{ props.event.ipAddress }}</dd>
      </div>
      <div>
        <dt>首次涉及账号</dt>
        <dd>{{ props.event.username ?? '—' }}</dd>
      </div>
      <div>
        <dt>首次触发</dt>
        <dd>{{ props.event.firstTime }}</dd>
      </div>
      <div>
        <dt>最近触发</dt>
        <dd>{{ props.event.lastTime }}</dd>
      </div>
      <div class="event-id">
        <dt>事件编号</dt>
        <dd>{{ props.event.id }}</dd>
      </div>
    </dl>
    <n-text depth="3" class="explanation">累计命中只统计触发策略的次数。达到阈值前的请求不计入。</n-text>
  </div>
</template>

<style scoped>
.event-detail {
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}

.outcome {
  display: grid;
  gap: 6px;
}

.headline {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 12px;
  font-size: 19px;
}

dl {
  display: grid;
  gap: 14px 20px;
  margin: 16px 0 0;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 176px), 1fr));
}

.facts {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 238px), 1fr));
}

dt, .explanation {
  font-size: 13px;
}

dt {
  opacity: 0.75;
}

dd {
  margin: 2px 0 0;
}

.event-id {
  grid-column: 1 / -1;
}

.n-divider {
  margin: 20px 0 16px;
}

p {
  margin: 6px 0;
}

.explanation {
  display: block;
  margin-top: 12px;
}
</style>
