# Whim 行为验证码

## 选择验证方式

在「系统配置」的内置配置里开启「登录验证码」，再编辑「登录验证方式」。单选时固定出题，多选时由服务端从勾选项中等概率抽取一种。新库默认开启登录验证码，选中以下五种题型。相邻两次可能抽到相同题型。

| 验证方式 | 编码 | 页面操作 |
| --- | --- | --- |
| 滑块拼图 | `SLIDER` | 把拼图块移到缺口 |
| 旋转对齐 | `ROTATE` | 顺时针转动中间的圆盘，让图案与外围衔接 |
| 滑动还原 | `CONCAT` | 向右移动下半幅图，拼合上下画面 |
| 文字点选 | `WORD_CLICK` | 从左到右读提示图，在背景中依次点击相应汉字 |
| 图标点选 | `ICON_CLICK` | 按提示顺序点选对应图标 |

拖动题松手提交，也可以用方向键微调、Shift 加速、回车确认。点选题可以撤销，选满后点击「确认验证」。使用键盘时，方向键移动光标，空格选取，退格撤销。换图、关闭或过期不会自动提交密码。

## 模块接入

1. 业务模块依赖 `com.whim:whim-captcha`，通过 Spring Boot 自动配置注入 `CaptchaService`。业务方检查开关与取图频率后调用 `createCaptcha(scene, source, types)`。登录场景名为 `systemLogin`，来源为服务端识别的客户端 IP。题型列表由服务端读取，登录接口不接收题型参数。
2. 把 `CaptchaChallenge` 放在禁止缓存的响应中。登录页面从 `GET /system/auth/captcha` 读取 `data.enabled` 和 `data.puzzle`，将挑战传给 [BehaviorCaptcha.vue](../../whim-vue/src/components/behaviorCaptcha/BehaviorCaptcha.vue)。按编号设置组件 `key`，传入 `puzzle`、`busy`、`expired`，监听 `refresh` 和 `submit`。
3. 在请求 DTO 上为 `CaptchaAnswer` 添加 `@Valid` 级联校验。服务端登录时复核开关，要求验证时拒绝缺失的作答，调用 `verifyCaptcha(scene, source, types, answer)`。签发和校验流程见 [AuthServiceImpl](../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/AuthServiceImpl.java)。
4. 验证时从 Redis 原子取出并删除答案。只有 `PASSED` 可以继续。有效挑战答错返回 `MISMATCH`，按业务策略记错。已过期、已消费、用途或来源不匹配、题型被移除时返回 `EXPIRED`，不记作答错。未使用的图到期自动清理。

## 图片与作答格式

图片字段为 PNG 数据 URL。完整画布为 340 × 180，浏览器应等比缩放。拖动题使用 `background` 和 `piece`，点选题使用 `background` 和 `prompt`。所有答案只在服务端保存。

- 拖动题提交 `id` 和 3～96 个 `{x, time}` 采样点。首点为原点，至少有一个时间为正且位于起终点之间的中间点。末点为松手或键盘确认位置。`x` 使用原图像素，范围为 0 至 `width - pieceWidth`。旋转题的全行程对应 360 度，滑动还原的全行程对应一幅图宽的循环平移。
- 点选题提交 `id` 和 `clickCount` 个 `{x, y, time}` 点。坐标从原图左上角开始，按点击顺序提交。当前从八个候选中点选三个目标，服务端逐一核对顺序和位置。
- 坐标和时间均为整数。`time` 为自第一次操作起的毫秒数，从 0 开始。拖动题时间非递减，点选题时间严格递增。操作时长不能超过挑战已签发时间。

## 背景和点选素材

五种题型共用山林、帆船、热气球、城市、行星、水母、树叶和镶嵌八种背景。每次在本地重新绘制，颜色和构图随机变化。同一实例选择主题时会跳过上一次的主题。多实例或并发访问时，同一用户仍可能连续看到相同主题。

文字点选从 512 个汉字中抽取，图标点选从 128 个图标中抽取，同一题内不重复。候选中心相隔至少 60 像素。题图中每个候选的倾角、比例、笔画粗细和描边颜色独立变化，提示图保留正向轮廓。

素材随模块打包，无须安装字体、访问外部图片服务或在构建时运行前端。两份 `.paths` 文件每行一个图案，首列是素材名，后面是空格分隔的绝对路径指令（`M L Q C Z`）。原点在图案中心，坐标单位为 0.1 像素。

- [汉字轮廓](src/main/resources/com/whim/captcha/words.paths)取自项目内的 Noto Sans SC，字重 640，等比缩放至长边 32 像素，绘制时填充轮廓。附 [SIL Open Font License 1.1](src/main/resources/com/whim/captcha/noto-sans-sc-LICENSE.txt)。
- [图标路径](src/main/resources/com/whim/captcha/icons.paths)取自 `@lucide/vue` 1.61.0，将 24 像素画布等比放大到 36 像素，使用圆角描线绘制。附 [Lucide 和 Feather 许可](src/main/resources/com/whim/captcha/lucide-LICENSE.txt)。

## 运行条件

多实例共用 Redis 并使用相同的[部署参数](../../docs/安全防护改造计划.md#部署参数)。默认有效期 120 秒，拖动允许误差 4 像素，最短拖动时间 120 毫秒，点选半径 22 像素，每实例最多同时绘图 4 张。请求频率、连续答错及处置时长由后台「防护策略」管理。

客户端轨迹只作为辅助信号。验证码不能替代身份认证、频率限制或两步验证。不要记录登录明文、验证码答案和操作轨迹。
