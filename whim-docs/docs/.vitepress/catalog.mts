export const guides = {
  deployment: { text: '部署指南', link: '/guide/部署指南.html' },
  organization: { text: '组织与岗位', link: '/guide/组织管理说明.html' },
  users: { text: '用户与角色', link: '/guide/用户管理说明.html' },
  encryption: { text: '请求加密', link: '/guide/请求加密说明.html' },
  events: { text: 'SSE 推送', link: '/guide/SSE推送说明.html' }
}

export const guideSections = [
  {
    text: guides.deployment.text,
    items: [{ text: '使用 Docker Compose 部署', link: guides.deployment.link }]
  },
  { text: '管理指南', items: [guides.organization, guides.users] },
  { text: '开发参考', items: [guides.encryption, guides.events] }
]
