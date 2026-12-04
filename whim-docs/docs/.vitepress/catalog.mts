export const guideSections = [
  {
    id: 'deploy',
    text: '部署指南',
    description: '准备运行环境，用 Docker Compose 部署并验证前后端服务。',
    items: [{ text: '使用 Docker Compose 部署', link: '/guide/部署指南.html' }]
  },
  {
    id: 'manage',
    text: '管理指南',
    description: '维护部门与岗位，为用户分配角色和相应的数据访问范围。',
    items: [
      { text: '组织与岗位', link: '/guide/组织管理说明.html' },
      { text: '用户与角色', link: '/guide/用户管理说明.html' }
    ]
  },
  {
    id: 'develop',
    text: '开发参考',
    description: '接入业务请求加密，通过 SSE 向已登录的客户端推送消息。',
    items: [
      { text: '请求加密', link: '/guide/请求加密说明.html' },
      { text: 'SSE 推送', link: '/guide/SSE推送说明.html' }
    ]
  }
]
