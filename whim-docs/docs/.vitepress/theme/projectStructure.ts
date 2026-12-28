export interface ProjectEntry {
  name: string
  description: string
  children?: ProjectEntry[]
}

function entry(name: string, description: string, children?: ProjectEntry[]): ProjectEntry {
  return { name, description, children }
}

// 框架模块共用 Maven 目录结构，插件 SDK 的包名分为 plugin 和 sdk 两级。
function frameworkModule(name: string, description: string, sources: ProjectEntry[]): ProjectEntry {
  const packagePath = name === 'whim-plugin-sdk' ? 'plugin/sdk' : name.slice('whim-'.length)
  return entry(`${name}/`, description, [
    entry(`src/main/java/com/whim/${packagePath}/`, 'Java 源码', sources),
    entry('src/main/resources/', '模块资源和自动配置'),
    entry('pom.xml', '模块依赖')
  ])
}

export const projectStructure: ProjectEntry[] = [
  entry('whim-framework/', '框架组件', [
    entry('pom.xml', '聚合 14 个框架模块'),
    frameworkModule('whim-core', '公共接口、异常、工具类和线程池', [
      entry('annotation/', '标记需要解密的请求'),
      entry('auth/', '当前用户、登录会话和身份信息'),
      entry('config/', '登录安全、请求加密和线程池配置'),
      entry('constant/', '各业务共用的缓存键'),
      entry('crypto/', '请求加解密与密钥文件读写'),
      entry('exception/', '业务、认证、权限和存储异常'),
      entry('utils/', '日期、金额、对象转换和数据脱敏工具')
    ]),
    frameworkModule('whim-plugin-sdk', '插件后端 SDK、生命周期和宿主服务接口', [
      entry('config/', '插件独立配置与接口权限校验'),
      entry('model/', '插件可读取的部门和员工信息'),
      entry('runtime/', '宿主通信和请求身份传递'),
      entry('service/', '插件可调用的组织、员工和字典服务'),
      entry('HostOperation.java', '标记宿主向插件开放的服务方法'),
      entry('HostServiceCatalog.java', '发现宿主开放的服务接口'),
      entry('PluginBridge.java', '调用其他插件的服务和发布事件'),
      entry('PluginDeadline.java', '检查当前插件请求是否超时'),
      entry('PluginEndpoint.java', '向获授权的插件提供服务'),
      entry('PluginEventHandler.java', '接收事务提交后发布的插件事件'),
      entry('PluginJob.java', '定义由宿主调度的插件任务'),
      entry('PluginLifecycle.java', '安装、启用、升级、停用和卸载时的回调'),
      entry('PluginResourceRegistry.java', '登记插件停用时需要释放的资源'),
      entry('PluginSettings.java', '读取当前插件版本的运行配置'),
      entry('WhimPluginApplication.java', '声明插件入口和业务包扫描范围')
    ]),
    frameworkModule('whim-excel', 'Excel 导入、导出和模板填充', [
      entry('annotation/', '列映射、必填校验、格式转换和单元格合并注解'),
      entry('builder/', '设置导入、导出和模板填充参数'),
      entry('config/', 'Excel 服务装配和默认读写配置'),
      entry('convert/', '字典、枚举和数字格式转换'),
      entry('core/', '逐行读取、分页取数和分批写入'),
      entry('exception/', 'Excel 导入过程中的异常'),
      entry('handler/', '处理工作表和单元格合并'),
      entry('model/', '导入结果和错误行信息'),
      entry('service/', '业务调用 Excel 读写功能的统一入口'),
      entry('utils/', '创建读写任务和设置文件下载响应')
    ]),
    frameworkModule('whim-file', '本地与对象存储、分片上传和流式下载', [
      entry('config/', '存储服务和文件上传参数配置'),
      entry('exception/', '上传会话不存在时的异常'),
      entry('handler/', '文件内容和下载数据流的处理接口'),
      entry('model/', '文件来源、元数据和分片信息'),
      entry('storage/', '本地存储、MinIO 和阿里云 OSS 的接口与实现'),
      entry('support/', '上传安全检查、缩略图生成和存储路径处理'),
      entry('FileStorageService.java', '统一处理文件上传、下载和删除')
    ]),
    frameworkModule('whim-web', '统一响应、异常处理、请求解密和 XSS 过滤', [
      entry('annotation/', '标记由业务自行清洗的接口或字段'),
      entry('config/', '注册过滤器、类型转换器和请求解密服务'),
      entry('converter/', '将请求参数转换为日期时间'),
      entry('filter/', 'IP 访问控制、请求解密和 XSS 过滤'),
      entry('handler/', '全局异常处理、响应封装和操作日志记录'),
      entry('model/', '统一的接口响应对象 Result'),
      entry('security/', '识别加密请求并校验解密要求'),
      entry('wrapper/', '封装解密或过滤后的请求内容')
    ]),
    frameworkModule('whim-log', '登录日志、操作日志和审计事件', [
      entry('annotation/', '声明需要记录的操作和排除字段'),
      entry('aspect/', '拦截业务操作并采集请求信息'),
      entry('config/', '日志切面和异步执行器配置'),
      entry('enums/', '操作类型和日志状态'),
      entry('event/', '登录日志和操作日志事件'),
      entry('publisher/', '发布登录日志事件'),
      entry('response/', '处理写入操作日志的响应内容')
    ]),
    frameworkModule('whim-json', 'JSON 序列化、日期格式和大整数处理', [
      entry('config/', 'Jackson 和日期时间格式配置'),
      entry('deserializer/', '读取 JSON 时去掉字符串首尾空白'),
      entry('module/', '大整数的 JSON 序列化规则'),
      entry('utils/', 'JSON 字符串与 Java 对象互转')
    ]),
    frameworkModule('whim-redis', 'Redis 客户端、缓存管理和分布式锁', [
      entry('config/', 'Redisson 客户端和本地缓存配置'),
      entry('executor/', '分布式读锁和写锁的执行器'),
      entry('handler/', '统一处理 Redis 键前缀'),
      entry('manager/', '管理 Spring 缓存和 Caffeine 本地缓存'),
      entry('utils/', '缓存读写、过期时间和 Redis 数据操作')
    ]),
    frameworkModule('whim-authenticator', '手机验证器绑定、动态码校验和恢复码', [
      entry('config/', '验证器服务和动态码参数配置'),
      entry('recovery/', '生成和校验恢复码'),
      entry('totp/', '验证器绑定凭据和动态码校验')
    ]),
    frameworkModule('whim-captcha', '行为验证码生成和一次性校验', [
      entry('config/', '验证码题型、有效期和校验参数'),
      entry('CaptchaAnswer.java', '提交的验证码编号和操作轨迹'),
      entry('CaptchaChallenge.java', '发给客户端的题目图片和作答提示'),
      entry('CaptchaService.java', '生成验证码并校验一次性答案'),
      entry('CaptchaType.java', '定义滑动、旋转和点选等题型'),
      entry('ClickRenderer.java', '绘制文字和图标点选题'),
      entry('PuzzleRenderer.java', '绘制拼图、旋转和滑动还原题')
    ]),
    frameworkModule('whim-satoken', '登录认证、会话管理和权限校验', [
      entry('annotation/', '登录、角色、权限和二次认证注解'),
      entry('config/', '认证拦截器和登录校验配置'),
      entry('constants/', '登录会话的存储键'),
      entry('context/', '为业务代码提供当前用户身份'),
      entry('security/', '账号体系管理和系统账号授权逻辑'),
      entry('service/', '为 Sa-Token 提供用户角色和权限'),
      entry('session/', '管理登录会话和 Redis 在线用户索引')
    ]),
    frameworkModule('whim-sse', 'SSE 连接管理和消息推送', [
      entry('config/', 'SSE 服务装配和连接参数'),
      entry('SseConnectionRegistry.java', '管理当前节点上的用户连接和消息队列'),
      entry('SseEvent.java', '定义推送事件的名称和内容'),
      entry('SseEventPublisher.java', '向指定用户推送消息或向在线用户广播')
    ]),
    frameworkModule('whim-snailjob', '定时任务客户端和执行日志上报', [
      entry('config/', '调度客户端注册和执行日志上报配置')
    ]),
    frameworkModule('whim-mybatisplus', '分页、数据权限、逻辑删除和审计字段填充', [
      entry('annotation/', '声明数据权限对应的操作和业务表'),
      entry('config/', '注册数据权限、分页、乐观锁和全表操作拦截器'),
      entry('handler/', '自动填充审计字段并记录逻辑删除信息'),
      entry('model/', '实体基类、分页参数、分页结果和数据范围'),
      entry('permission/', '计算当前操作的数据范围并过滤查询结果')
    ])
  ]),
  entry('whim-modules/', '业务模块', [
    entry('pom.xml', '业务模块聚合配置'),
    entry('whim-system/', '系统管理', [
      entry('pom.xml', '模块依赖'),
      entry('src/main/', '系统业务源码和 Mapper 映射文件', [
        entry('java/com/whim/system/', '用户、组织、权限和文件管理等系统业务', [
          entry('config/', '系统业务配置'),
          entry('event/', '业务事件'),
          entry('job/', '定时任务执行器'),
          entry('listener/', '日志、公告等事件监听器'),
          entry('mapper/', '数据访问接口'),
          entry('model/', '系统业务的请求、实体、枚举和返回对象', [
            entry('dto/', '请求参数'),
            entry('entity/', '数据库实体'),
            entry('enums/', '业务枚举'),
            entry('vo/', '返回给调用方的数据')
          ]),
          entry('service/', '用户、组织、权限等业务服务接口', [
            entry('impl/', '业务服务实现')
          ])
        ]),
        entry('resources/mapper/', 'Mapper XML 映射文件')
      ])
    ]),
    entry('whim-plugin/', '插件管理', [
      entry('pom.xml', '模块依赖'),
      entry('src/main/', '插件宿主源码和版本信息', [
        entry('java/com/whim/plugin/', '插件的安装、加载、运行和升级逻辑', [
          entry('config/', '插件宿主配置'),
          entry('database/', '插件表结构和数据库迁移'),
          entry('mapper/', '插件数据访问接口'),
          entry('model/', '插件管理的请求、实体和返回对象', [
            entry('dto/', '请求参数'),
            entry('entity/', '数据库实体'),
            entry('vo/', '接口返回数据')
          ]),
          entry('runtime/', '插件运行环境', [
            entry('archive/', '插件包解析和版本兼容检查'),
            entry('development/', '本地开发与联调'),
            entry('execution/', '插件调用、任务和事件执行'),
            entry('host/', '宿主服务接入'),
            entry('lifecycle/', '插件生命周期管理'),
            entry('web/', '插件请求处理')
          ]),
          entry('service/', '安装、授权、升级和运行管理接口', [
            entry('impl/', '插件管理服务实现')
          ]),
          entry('support/', '插件锁等公共支持类')
        ]),
        entry('resources/whim/', '宿主版本和插件 API 版本信息')
      ])
    ])
  ]),
  entry('whim-start/', 'Spring Boot 主应用', [
    entry('pom.xml', '主应用依赖和打包配置'),
    entry('src/main/', '主应用启动代码、接口和配置文件', [
      entry('java/com/whim/', '主应用入口和接口控制器', [
        entry('WhimApplication.java', '主应用启动类'),
        entry('controller/', '按业务划分的 HTTP 接口', [
          entry('system/', '系统管理接口'),
          entry('monitor/', '运行监控接口'),
          entry('plugin/', '插件管理和调用接口')
        ])
      ]),
      entry('resources/', '应用配置和数据库迁移脚本', [
        entry('application.yml', '公共配置'),
        entry('application-dev.yml', '开发环境配置'),
        entry('application-prod.yml', '生产环境配置'),
        entry('db/migration/', '主应用 Flyway 迁移脚本')
      ])
    ])
  ]),
  entry('whim-extend/', '独立运行的扩展服务', [
    entry('pom.xml', '扩展服务聚合配置'),
    entry('whim-snailjob-server/', 'SnailJob 调度中心', [
      entry('pom.xml', '调度中心依赖和打包配置'),
      entry('Dockerfile', '调度中心镜像构建文件'),
      entry('src/main/', '调度中心源码和运行配置', [
        entry('java/com/whim/', '调度中心的 Java 根包', [
          entry('snailjob/server/', '启动类和初始化逻辑')
        ]),
        entry('resources/', '调度中心配置和数据库初始化脚本', [
          entry('application.yml', '公共配置'),
          entry('application-dev.yml', '开发环境配置'),
          entry('application-prod.yml', '生产环境配置'),
          entry('db/snailjob/', '调度中心数据库脚本')
        ])
      ])
    ])
  ]),
  entry('plugins/', '本地插件工程，由 Maven 的 dev 配置引入', [
    entry('pom.xml', '本地插件聚合、编译和打包配置'),
    entry('whim-app-package/', '软件包管理插件', [
      entry('pom.xml', '插件后端依赖'),
      entry('plugin.project.json', '插件工程配置'),
      entry('dev.env.example', '本地联调环境变量示例'),
      entry('frontend/', '插件前端工程'),
      entry('src/main/', '软件包管理插件的后端源码和资源', [
        entry('java/com/whim/', '软件包管理插件的 Java 根包', [
          entry('plugins/apppackage/', '插件后端代码')
        ]),
        entry('plugin/', '插件清单、注册信息、图标和迁移脚本', [
          entry('whim-plugin.json', '插件清单'),
          entry('registration.json', '插件注册信息'),
          entry('logo.png', '插件图标'),
          entry('database/migration/', '插件数据库迁移脚本')
        ])
      ])
    ])
  ]),
  entry('whim-vue/', 'Vue 管理后台', [
    entry('packages/plugin-sdk/', '插件前端 SDK'),
    entry('public/', '静态文件'),
    entry('src/', '管理后台的 Vue 页面、组件和业务逻辑', [
      entry('main.ts', '应用入口'),
      entry('App.vue', '根组件'),
      entry('api/', '请求封装和公共接口'),
      entry('assets/', '图片、字体和样式资源'),
      entry('components/', '公共组件'),
      entry('config/', '应用配置'),
      entry('directive/', '角色和权限指令'),
      entry('hooks/', '公共组合式函数'),
      entry('layout/', '页面布局'),
      entry('plugins/', '消息提示、加载进度条等组件服务'),
      entry('router/', '路由配置'),
      entry('stores/', 'Pinia 状态管理'),
      entry('types/', 'TypeScript 类型声明'),
      entry('utils/', '工具函数'),
      entry('views/', '业务页面')
    ]),
    entry('deploy/nginx/', 'Nginx 配置模板'),
    entry('scripts/', '构建辅助脚本'),
    entry('package.json', '前端依赖和运行命令'),
    entry('pnpm-workspace.yaml', 'pnpm 工作区配置'),
    entry('vite.config.ts', 'Vite 构建和开发代理配置'),
    entry('.env.example', '环境变量示例'),
    entry('Dockerfile', '前端镜像构建文件'),
    entry('compose.yaml', '前端容器配置')
  ]),
  entry('whim-docs/', 'VitePress 文档站', [
    entry('docs/', '文档页面、站点配置和静态文件', [
      entry('.vitepress/', '站点导航、主题和自定义组件', [
        entry('config.mts', '站点配置'),
        entry('catalog.mts', '导航和侧边栏目录'),
        entry('theme/', '主题组件、样式和资源')
      ]),
      entry('guide/', '快速开始、开发文档、常见问题和更新日志'),
      entry('public/', '静态资源'),
      entry('index.md', '文档首页')
    ]),
    entry('package.json', '文档站依赖和运行命令'),
    entry('开发文档编写计划.md', '开发文档清单和编写进度')
  ]),
  entry('docs/', '仓库内的技术文档'),
  entry('EasyCode/', 'Java 和 Mapper XML 代码生成模板'),
  entry('tools/plugin-dev/', '插件命令行工具、工程模板和打包配置'),
  entry('scripts/', '请求加密密钥生成脚本'),
  entry('.apifox/', 'Apifox 项目配置'),
  entry('.codex/', '项目开发技能'),
  entry('.run/', 'IDEA 运行配置'),
  entry('pom.xml', 'Maven 模块聚合、依赖版本和构建配置'),
  entry('whim', '插件命令行入口'),
  entry('whim.cmd', 'Windows 插件命令行入口'),
  entry('Dockerfile', '后端镜像构建文件'),
  entry('compose.yaml', '后端和调度中心的容器配置'),
  entry('.env.example', '环境变量示例'),
  entry('.dockerignore', 'Docker 构建时忽略的文件'),
  entry('.gitignore', 'Git 忽略规则'),
  entry('AGENTS.md', '仓库开发约定'),
  entry('README.md', '项目说明')
]
