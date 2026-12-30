const introduction = { text: '项目简介', link: '/guide/开发文档/开发入门/项目简介.html' }
const projectStructure = { text: '项目结构', link: '/guide/开发文档/开发入门/项目结构.html' }
const developmentStandards = { text: '开发规范', link: '/guide/开发文档/开发入门/开发规范.html' }
const architecture = { text: '项目架构图', link: '/guide/开发文档/开发入门/项目架构图.html' }
const componentOverview = { text: '组件概览', link: '/guide/开发文档/框架组件/组件概览.html' }
// 公共组件只收录业务可直接复用且已有用法说明的页面，完整模块目录见项目结构。
const sharedComponents = [
  'whim-core',
  'whim-json',
  'whim-log',
  'whim-file',
  'whim-excel',
  'whim-captcha',
  'whim-redis',
  'whim-sse'
].map(name => ({ text: name, link: `/guide/开发文档/框架组件/${name}.html` }))

export const developmentSidebar = [
  { text: '开发入门', items: [introduction, projectStructure, developmentStandards, architecture] },
  { text: '公共组件', items: [componentOverview, ...sharedComponents] }
]

export const guides = {
  start: { text: '快速开始', link: '/guide/快速开始.html' },
  development: { text: '开发文档', link: introduction.link, activeMatch: '^/guide/开发文档(?:/|$)' },
  faq: { text: '常见问题', link: '/guide/常见问题.html' },
  changelog: { text: '更新日志', link: '/guide/更新日志.html' }
}
