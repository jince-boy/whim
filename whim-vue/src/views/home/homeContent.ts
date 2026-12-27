export const technologyGroups = [
  {
    title: '前端技术栈',
    icon: 'panels-top-left',
    items: [
      ['Vue 3.5', '界面框架'],
      ['TypeScript 6', '类型系统'],
      ['Naive UI 2', '组件库'],
      ['Pinia 4', '状态管理'],
      ['Vue Router 5', '动态路由'],
      ['Vite 8', '开发与构建'],
      ['Axios', 'HTTP 请求'],
      ['ECharts 6', '图表可视化'],
    ],
  },
  {
    title: '后端技术栈',
    icon: 'code',
    items: [
      ['Java 25', '运行与编译'],
      ['Spring Boot 4.1.1', '应用框架'],
      ['MyBatis-Plus 3.5.15', '持久化'],
      ['Sa-Token 1.46.0', '身份与权限'],
      ['Redisson 4.3.0', 'Redis 客户端'],
      ['Lock4j 2.2.7', '分布式锁'],
      ['Apache Fesod', 'Excel 读写'],
      ['Maven', '多模块构建'],
    ],
  },
  {
    title: '基础设施与扩展',
    icon: 'database',
    items: [
      ['MySQL', '业务数据库'],
      ['Redis', '缓存与会话'],
      ['Flyway', '数据库迁移'],
      ['SnailJob 2.0.2', '分布式调度'],
      ['MinIO / 阿里云 OSS', '对象存储'],
      ['Whim Plugin SDK', '插件开发'],
      ['Nginx', '反向代理'],
      ['Docker Compose', '容器部署'],
    ],
  },
] as const

// 使用 V1__init.sql 中的内置菜单 ID，管理员修改菜单名称、路径或路由名后仍能定位原入口。
export const capabilities = [
  {
    icon: 'app-window',
    title: '插件扩展',
    description: '从市场或本地安装 Java 插件，按需授权、切换版本，查看调用耗时和熔断记录。',
    menuIds: ['2400', '4600'],
  },
  {
    icon: 'shield-check',
    title: '登录与安全',
    description: '支持五种行为验证码、动态码和恢复码。可按风险限制登录频率、封禁 IP 并追溯事件。',
    menuIds: ['2610', '2620', '2630'],
  },
  {
    icon: 'clock',
    title: '任务调度',
    description: '接入 SnailJob 后，可在内嵌控制台设置执行计划、查看任务日志并排查失败原因。',
    menuIds: ['4700'],
  },
  {
    icon: 'users',
    title: '组织与权限',
    description: '按部门和岗位管理成员。账号可拥有多个角色，每项操作按授权角色确定数据范围。',
    menuIds: ['1000', '1100', '1200', '1300'],
  },
  {
    icon: 'folder-open',
    title: '文件与表格',
    description: '支持本地与对象存储、分片续传和 Excel 流式读写。图片预览只返回重新编码的 PNG。',
    menuIds: ['1800'],
  },
  {
    icon: 'bell',
    title: '公告与消息',
    description: '发布图文公告，通过 SSE 实时提醒在线用户。支持定向推送和全员广播。',
    menuIds: ['2100'],
  },
  {
    icon: 'activity',
    title: '运行监控',
    description: '查看服务器资源用量和接口响应趋势，排查缓存、数据库连接池和慢 SQL 问题。',
    menuIds: ['4300', '4400', '4500', '4200'],
  },
  {
    icon: 'scroll-text',
    title: '会话与审计',
    description: '核对登录时间、来源 IP 与操作记录，定位异常访问，必要时将指定会话强制下线。',
    menuIds: ['4100', '3100', '3200'],
  },
  {
    icon: 'sliders-horizontal',
    title: '站点与导航',
    description: '维护站点标题、Logo 和数据字典，配置外链与内嵌页面，按用户、角色或部门指定首页。',
    menuIds: ['1900', '1500', '2300', '1600'],
  },
] as const
