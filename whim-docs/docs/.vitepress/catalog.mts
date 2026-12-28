const introduction = { text: '项目简介', link: '/guide/开发文档/开发入门/项目简介.html' }
const projectStructure = { text: '项目结构', link: '/guide/开发文档/开发入门/项目结构.html' }
const developmentStandards = { text: '开发规范', link: '/guide/开发文档/开发入门/开发规范.html' }

export const developmentSidebar = [
  { text: '开发入门', items: [introduction, projectStructure, developmentStandards] }
]

export const guides = {
  start: { text: '快速开始', link: '/guide/快速开始.html' },
  development: { text: '开发文档', link: introduction.link, activeMatch: '^/guide/开发文档(?:/|$)' },
  faq: { text: '常见问题', link: '/guide/常见问题.html' },
  changelog: { text: '更新日志', link: '/guide/更新日志.html' }
}
