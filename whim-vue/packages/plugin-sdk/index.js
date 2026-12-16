import { defineComponent, inject, provide } from 'vue'

const collectionKey = Symbol('分组列表')
const formKey = Symbol('表单')

function requireParent(key, name) {
  const parent = inject(key, null)
  if (!parent) throw new Error('请将组件放在 ' + name + ' 内')
  return parent
}

function register(target, key, value) {
  if (Object.hasOwn(target, key)) throw new Error('页面声明重复：' + key)
  target[key] = value
}

// Vue 只在开发机执行组件的 setup。产物仅包含将要由宿主渲染的字段及布局。
function component(name, props, collect) {
  return defineComponent({
    name, props, inheritAttrs: false,
    setup(values, { attrs, slots }) {
      if (Object.keys(attrs).length) throw new Error(name + ' 存在不支持的属性：' + Object.keys(attrs).join('、'))
      collect(values)
      return () => slots.default?.() ?? null
    },
  })
}

const text = { type: String, required: true }
export const pageKey = Symbol('页面')
export const PluginCollection = component('PluginCollection', {
  operation: text, title: text, groupBy: text, initialGroup: text, currentLabel: text,
}, ({ operation, title, groupBy, initialGroup, currentLabel }) => {
  const page = requireParent(pageKey, 'buildPlugin')
  if (page.collection) throw new Error('每个插件只能定义一个列表页面')
  const view = {
    groupBy, initialGroup, states: Object.create(null), currentLabel,
    columns: Object.create(null), metrics: Object.create(null), details: Object.create(null),
  }
  page.collection = { operation, title, view }
  provide(collectionKey, { page, view })
})

function displayField(name, section) {
  return component(name, { field: text, title: text }, ({ field, title }) => {
    const { view } = requireParent(collectionKey, 'PluginCollection')
    register(view[section], field, title)
  })
}

export const PluginColumn = displayField('PluginColumn', 'columns')
export const PluginDetail = displayField('PluginDetail', 'details')
export const PluginMetric = displayField('PluginMetric', 'metrics')
export const PluginState = component('PluginState', { value: { type: Number, required: true }, title: text }, ({ value, title }) => {
  const { view } = requireParent(collectionKey, 'PluginCollection')
  register(view.states, value, title)
})

export const PluginAction = component('PluginAction', {
  operation: text, title: text, intent: text, statuses: Array,
}, ({ operation, title, intent, statuses }) => {
  const { page } = requireParent(collectionKey, 'PluginCollection')
  register(page.actions, operation, { title, intent, statuses })
})

export const PluginForm = component('PluginForm', { operations: { type: Array, required: true } }, ({ operations }) => {
  const { page } = requireParent(collectionKey, 'PluginCollection')
  if (!operations.length) throw new Error('表单至少需要关联一个操作')
  const fields = Object.create(null)
  for (const code of operations) register(page.forms, code, fields)
  provide(formKey, fields)
})

export const PluginField = component('PluginField', {
  name: text, multiline: Boolean, immutable: Boolean,
}, ({ name, multiline, immutable }) => {
  const fields = requireParent(formKey, 'PluginForm')
  register(fields, name, { immutable: immutable || undefined, multiline: multiline || undefined })
})
