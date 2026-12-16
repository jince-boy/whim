/** 与 AppPackagePlugin 的操作注册对应，前端构建时校验绑定。 */
export const operations = {
  page: 'page',
  create: 'add',
  edit: 'update',
  publish: 'publish',
  withdraw: 'withdraw',
  remove: 'delete',
} as const

export const states = { draft: 0, published: 1, withdrawn: 2 } as const
