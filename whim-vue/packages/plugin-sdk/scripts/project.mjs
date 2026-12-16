import Ajv from 'ajv'

// 只从 Java 请求模型接受输入约束。Vue 可以排列表单并声明表现形式，不能替换授权、查询或字段校验。
function bindFields(code, fields, form, groupBy) {
  const keys = Object.keys(fields)
  const fixed = ['id', 'revision', groupBy]
  let order = keys
  if (form) {
    const inputs = keys.filter(key => !fixed.includes(key))
    const layout = Object.keys(form)
    if (inputs.length !== layout.length || layout.some(key => !inputs.includes(key))) {
      throw new Error(code + ' 的表单字段与 Java 请求模型不一致')
    }
    order = [...fixed.filter(key => Object.hasOwn(fields, key)), ...layout]
  }
  return Object.fromEntries(order.map(key => {
    const { title, type, min, max, maxLength, required, initial, options, extensions } = fields[key]
    const { immutable, multiline } = form?.[key] ?? {}
    if (multiline && type !== 'text') throw new Error(code + ' 的多行输入必须是文本字段')
    return [key, { title, type, min, max, maxLength, required, initial, options, extensions, immutable, multiline }]
  }))
}

export function assembleProject(metadata, backend, page) {
  if (metadata.operations || metadata.version !== backend.version || metadata.version !== page.version) {
    throw new Error('工程清单不能内嵌操作，清单与前后端版本号必须一致')
  }
  const { operation: menu, title, view } = page.collection
  const { groupBy, initialGroup } = view
  const list = backend.operations[menu]
  if (!list || list.public || page.actions[menu] || !Object.hasOwn(list.fields[groupBy]?.options ?? {}, initialGroup)) {
    throw new Error('列表操作、分组字段或初始分组与 Java 声明不一致')
  }
  for (const key of ['data', 'total', ...Object.keys(view.metrics)]) {
    if (!Object.hasOwn(list.output ?? {}, key)) throw new Error('列表缺少返回字段：' + key)
  }
  for (const code of [...Object.keys(page.actions), ...Object.keys(page.forms)]) {
    if (!Object.hasOwn(backend.operations, code) || backend.operations[code].public || code === menu) {
      throw new Error('页面引用了未注册或非后台操作：' + code)
    }
  }
  const operations = Object.create(null)
  for (const [code, backendAction] of Object.entries(backend.operations)) {
    const isMenu = code === menu
    const ui = page.actions[code]
    if (!isMenu && !ui && !backendAction.public) throw new Error('后台操作缺少页面绑定：' + code)
    if (ui?.statuses?.some(state => !Object.hasOwn(view.states, state))) {
      throw new Error('操作引用了未知的记录状态：' + code)
    }
    const form = page.forms[code]
    if (['create', 'edit'].includes(ui?.intent) !== Boolean(form)) {
      throw new Error('表单必须绑定到对应的新增或编辑操作：' + code)
    }
    const { action, acceptFile, optionalFile, requiresDownload, requiresUpload, output, fields, statements } = backendAction
    operations[code] = {
      title: isMenu ? title : backendAction.title ?? ui?.title,
      action, showInMenu: isMenu || undefined, view: isMenu ? view : undefined,
      intent: ui?.intent, statuses: ui?.statuses, public: backendAction.public,
      acceptFile, optionalFile, requiresDownload, requiresUpload, output,
      fields: bindFields(code, fields, form, groupBy), statements,
    }
  }
  const { capabilities, database, ...identity } = metadata
  const manifest = { ...identity, operations, capabilities, database }
  // 用 Java SDK 随构建输出的同版规范做预检，宿主安装时独立重新校验。
  const validate = new Ajv({ strict: false, ownProperties: true }).compile(backend.schema)
  const json = JSON.stringify(manifest, null, 2)
  if (!validate(JSON.parse(json))) {
    const error = validate.errors[0]
    throw new Error('生成的安装清单不符合 SDK 规范，位置 ' + error.instancePath + '，约束 ' + error.keyword)
  }
  // 仅合并数组项之间的换行，保留字符串内的每个字符和已审核清单的排版。
  return json.replace(/\[\n((?: +(?:"(?:[^"\\]|\\.)*"|-?\d+|null|true|false),?\n)+) *\]/g,
    (_, items) => '[' + items.trim().replace(/,\n +/g, ', ') + ']') + '\n'
}
