---
description: whim-captcha 提供五种行为验证码。使用 CaptchaService 生成验证码，通过前端组件收集作答，在业务服务中完成一次性校验。
---

<script setup>
import CaptchaExamples from '../../../.vitepress/theme/CaptchaExamples.vue'
</script>

# whim-captcha

`whim-captcha` 提供滑块拼图、旋转对齐、滑动还原、文字点选和图标点选五种行为验证码。后端用 [CaptchaService](../../../../../whim-framework/whim-captcha/src/main/java/com/whim/captcha/CaptchaService.java) 生成验证码、校验作答，前端用 [BehaviorCaptcha.vue](../../../../../whim-vue/src/components/behaviorCaptcha/BehaviorCaptcha.vue) 展示题目、采集操作轨迹。

<CaptchaExamples />

## 引入组件

在业务模块的 `pom.xml` 中加入依赖。`whim-system` 已经引入，可直接使用。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-captcha</artifactId>
</dependency>
```

组件在本地绘图，用 Redis 暂存答案。配置好 Redis 后，在带有 `@RequiredArgsConstructor` 的业务服务中注入 `CaptchaService`。

```java
private final CaptchaService captchaService;
```

## 生成验证码

以提交反馈为例，在业务服务中定义用途和允许的[题型](../../../../../whim-framework/whim-captcha/src/main/java/com/whim/captcha/CaptchaType.java)。只指定一种时固定使用该题型，指定多种时每次随机选取一种。

```java
private static final String CAPTCHA_SCENE = "feedback";
private static final List<CaptchaType> CAPTCHA_TYPES = List.of(
        CaptchaType.SLIDER, CaptchaType.WORD_CLICK);
```

调用 `createCaptcha(scene, source, types)` 生成验证码。这里用服务端获取的客户端 IP 作为请求来源。

```java
CaptchaChallenge puzzle = captchaService.createCaptcha(
        CAPTCHA_SCENE, IPUtils.getClientIpAddress(), CAPTCHA_TYPES);
```

将返回的 [CaptchaChallenge](../../../../../whim-framework/whim-captcha/src/main/java/com/whim/captcha/CaptchaChallenge.java) 发给前端，响应头设置 `Cache-Control: no-store`，避免复用旧题。

| 字段 | 用途 |
| --- | --- |
| `id`、`type`、`expiresIn` | 题目编号、题型和有效秒数 |
| `width`、`height`、`background` | 原图宽高和背景图，图片可直接用作 `src` |
| `piece`、`pieceWidth` | 拖动题的活动图层和滑块宽度 |
| `prompt`、`clickCount` | 点选题的顺序提示图和需要点选的数量 |

## 展示验证码

将题目传给 `BehaviorCaptcha`。组件会根据题型展示图片，完成操作后通过 `submit` 返回 `{ id, track }`。

```vue
<BehaviorCaptcha
  v-if="puzzle"
  :key="puzzle.id"
  :puzzle="puzzle"
  :busy="submitting"
  :expired="expired"
  @refresh="refreshCaptcha"
  @submit="submitFeedback"
/>
```

- `submitFeedback(answer)` 将 `answer` 放进反馈表单的 `captcha` 字段，随表单一起提交。提交期间将 `submitting` 设为 `true`，防止重复操作。
- 根据 `expiresIn` 设置过期时间。到期后将 `expired` 设为 `true`，组件会显示刷新按钮。
- `refreshCaptcha` 重新获取题目并重置过期时间。用 `puzzle.id` 作为 `key`，换题时组件会清空上一次的操作轨迹。

::: details 自己实现客户端时，如何填写 track？

坐标按原图尺寸计算。`time` 是从第一次操作开始经过的毫秒数，首点为 0。坐标和时间都取整数。

| 题型 | 轨迹格式 |
| --- | --- |
| `SLIDER`、`ROTATE`、`CONCAT` | 3～96 个 `{ x, time }`，包含起点、中间采样点和结束点。`x` 是滑块的水平偏移量，从 0 开始，最大为 `width - pieceWidth`。 |
| `WORD_CLICK`、`ICON_CLICK` | 按点选顺序提交 `clickCount` 个 `{ x, y, time }`。坐标原点在图片左上角。 |

图层变换和坐标换算可参考 [useBehaviorCaptcha.ts](../../../../../whim-vue/src/components/behaviorCaptcha/hooks/useBehaviorCaptcha.ts)。
:::

## 校验作答

在反馈请求 DTO 中添加 [CaptchaAnswer](../../../../../whim-framework/whim-captcha/src/main/java/com/whim/captcha/CaptchaAnswer.java) 字段，控制器用 `@Valid` 校验请求 DTO。

```java
@NotNull(message = "请完成安全验证")
@Valid
@ToString.Exclude
private CaptchaAnswer captcha;
```

保存反馈前调用 `verifyCaptcha`。用途和请求来源要与生成验证码时一致，题型列表以提交时服务端允许的范围为准。

```java
CaptchaService.Verification result = captchaService.verifyCaptcha(
        CAPTCHA_SCENE, IPUtils.getClientIpAddress(), CAPTCHA_TYPES, parameter.getCaptcha());
if (result == CaptchaService.Verification.EXPIRED) {
    throw new IllegalArgumentException("验证码已失效，请重新验证");
}
if (result != CaptchaService.Verification.PASSED) {
    throw new IllegalArgumentException("验证未通过，请重新验证");
}
```

**只有 `PASSED` 才能继续保存反馈。** 每道题只能校验一次，答错后需要重新获取。题目过期、已使用、来源或用途不匹配、题型已停用时，组件返回 `EXPIRED`。业务需要统计答错次数时，只累计 `MISMATCH`。

项目中的实际用法见 [AuthServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/AuthServiceImpl.java) 的 `createCaptcha` 和 `getCaptchaError`，前端接入见 [useLogin.ts](../../../../../whim-vue/src/views/login/hooks/useLogin.ts)。

## 配置

在 [application.yml](../../../../../whim-start/src/main/resources/application.yml) 的 `whim.captcha` 下调整以下[配置项](../../../../../whim-framework/whim-captcha/src/main/java/com/whim/captcha/config/CaptchaProperties.java)。多实例部署时，各实例共用 Redis 并保持配置一致。

| 配置项 | 默认值 | 范围 | 作用 |
| --- | --- | --- | --- |
| `expires-seconds` | 120 秒 | 30～600 | 从出题开始计算的有效时间。 |
| `tolerance-pixels` | 4 像素 | 1～8 | 拖动结束时允许的水平偏差，按原图计算。 |
| `click-radius-pixels` | 22 像素 | 8～28 | 点选时每个目标的有效半径。 |
| `min-drag-millis` | 120 毫秒 | 0～1000 | 从开始拖动到确认的最短时间。 |
| `render-concurrency` | 4 | 1～64 | 单个实例同时绘图的上限。名额用完时返回 HTTP 429，提示稍后重试。 |
