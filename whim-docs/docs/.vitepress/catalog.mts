const introduction = { text: '项目简介', link: '/guide/开发文档/开发入门/项目简介.html' }
const projectStructure = { text: '项目结构', link: '/guide/开发文档/开发入门/项目结构.html' }
const developmentStandards = { text: '开发规范', link: '/guide/开发文档/开发入门/开发规范.html' }
const architecture = { text: '项目架构图', link: '/guide/开发文档/开发入门/项目架构图.html' }
const frameworkOverview = { text: '组件概览', link: '/guide/开发文档/框架组件/组件概览.html' }
const frameworkComponents = [
  'whim-authenticator',
  'whim-captcha',
  'whim-core',
  'whim-excel',
  'whim-file',
  'whim-json',
  'whim-log',
  'whim-mybatisplus',
  'whim-plugin-sdk',
  'whim-redis',
  'whim-satoken',
  'whim-snailjob',
  'whim-sse',
  'whim-web'
].map(name => ({ text: name, link: `/guide/开发文档/框架组件/${name}.html` }))

export const developmentSidebar = [
  { text: '开发入门', items: [introduction, projectStructure, developmentStandards, architecture] },
  { text: '框架组件', items: [frameworkOverview, ...frameworkComponents] }
]

export const guides = {
  start: { text: '快速开始', link: '/guide/快速开始.html' },
  development: { text: '开发文档', link: introduction.link, activeMatch: '^/guide/开发文档(?:/|$)' },
  faq: { text: '常见问题', link: '/guide/常见问题.html' },
  changelog: { text: '更新日志', link: '/guide/更新日志.html' }
}
