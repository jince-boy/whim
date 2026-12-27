import { computed, h, onBeforeUnmount, onMounted, reactive, ref, shallowRef, useTemplateRef } from 'vue'
import { NButton, NFlex, NTag, NText, useDialog, useMessage, type DataTableColumns } from 'naive-ui'
import { TableAction, useFormDialog, useUserStore } from '@whim/plugin-sdk'
import ApplicationForm from '../components/ApplicationForm.vue'
import { api, result } from './api'
import { platformName, states, type Release, type Application, type Action } from './types'
import type ReleaseForm from '../form.vue'

/** 维护应用选择、筛选条件和版本操作；过时响应不能覆盖新选中的应用。 */
export function useReleases() {
  const user = useUserStore()
  const can = (name: string) => user.hasPermission('plugin:appPackage:' + name)
  const message = useMessage()
  const dialog = useDialog()
  const { openFormDialog } = useFormDialog()
  const loading = ref(false)
  const saving = ref(false)
  const error = ref('')
  const rows = shallowRef<Release[]>([])
  const apps = shallowRef<Application[]>([])
  const appCode = ref('default')
  const currentApp = computed(() => apps.value.find(item => item.appCode === appCode.value))
  const applicationOptions = computed(() => apps.value.map(item => ({
    value: item.appCode, label: item.name + ' · ' + item.appCode,
  })))
  const page = ref(1)
  const size = ref(10)
  const total = ref(0)
  const platform = ref<string | null>(null)
  const channel = ref<string | null>(null)
  const status = ref<string | null>(null)
  const keyword = ref('')
  const versionName = ref('')
  const showEditor = ref(false)
  const editing = shallowRef<Release>()
  const detail = shallowRef<Release>()
  const integration = ref(false)
  const loadingApplications = ref(false)
  const expanding = shallowRef<Release>()
  const percent = ref<number | null>(100)
  const editor = useTemplateRef<InstanceType<typeof ReleaseForm>>('editor')
  let request: AbortController | undefined
  let disposed = false

  /** 后台错误使用服务端提供的中文信息，关闭页面后忽略取消提示。 */
  function report(reason: unknown) {
    // 宿主已统一展示 HTTP 请求异常，插件只提示本地校验和业务结果错误。
    if (disposed || (reason instanceof Error && 'isAxiosError' in reason)) return
    message.error(reason instanceof Error ? reason.message : '操作失败，请重试')
  }

  /** 切换应用或筛选条件时从首页读取，删除末行时退回上一有效页。 */
  async function refresh(target = 1) {
    request?.abort()
    const current = new AbortController()
    request = current
    loading.value = true
    error.value = ''
    page.value = target
    try {
      const params = {
        appCode: appCode.value, pageNum: target, pageSize: size.value,
        ...(platform.value && { platform: platform.value }),
        ...(channel.value && { channel: channel.value }),
        ...(status.value && { status: status.value }),
        ...(versionName.value && { versionName: versionName.value }),
      }
      const data = await result(api.page({ params, signal: current.signal }))
      if (current.signal.aborted) return
      if (!data.data.length && target > 1) return refresh(Math.max(1, Number(data.pages)))
      rows.value = data.data as Release[]
      total.value = Number(data.total)
    } catch (reason) {
      if (!current.signal.aborted) {
        error.value = reason instanceof Error ? reason.message : '无法读取版本列表'
        rows.value = []
        total.value = 0
      }
    } finally {
      if (request === current) loading.value = false
    }
  }

  /** 应用目录为共享配置，只有版本权限的原有角色可继续使用默认应用。 */
  async function loadApplications() {
    if (!can('applications')) return
    loadingApplications.value = true
    try {
      apps.value = await result(api.applications()) as Application[]
    } finally {
      loadingApplications.value = false
    }
  }

  onMounted(() => {
    loadApplications().catch(report)
    refresh()
  })
  onBeforeUnmount(() => {
    disposed = true
    request?.abort()
  })

  /** 提交版本名称筛选。 */
  function search() {
    versionName.value = keyword.value.trim()
    refresh()
  }

  /** 新应用使用空筛选条件，避免把其他应用的记录显示在新标题下。 */
  function reset() {
    keyword.value = ''
    platform.value = channel.value = status.value = null
    rows.value = []
    search()
  }

  /** 新建成功后切到新应用，改名只刷新目录，保留当前筛选、页码和版本列表。 */
  function openApplication(app?: Application) {
    const saveButton = reactive({ disabled: !!app })
    let createdCode = ''
    const controller = openFormDialog({
      title: app ? '修改应用' : '新增应用',
      width: 540,
      formComponent: ApplicationForm,
      formProps: {
        initialModel: app,
        applications: apps.value,
        onNameChange: (name: string) => { saveButton.disabled = !!app && name.trim() === app.name },
        onConfirm: () => { if (!saveButton.disabled) void controller.submit() },
      },
      modalProps: {
        positiveText: app ? '保存修改' : '创建应用',
        positiveButtonProps: saveButton,
      },
      onSubmit(model) {
        const name = model.name.trim()
        // 客户端依赖应用标识，改名只提交主键、修订号和新名称。
        if (app) return api.updateApp({ data: { id: app.id, revision: app.revision, name } })
        createdCode = model.appCode.trim()
        return api.addApp({ data: { name, appCode: createdCode } })
      },
      successMessage: app ? '应用名称已更新' : '应用已创建',
      async onSuccess() {
        await loadApplications()
        if (disposed || app) return
        appCode.value = createdCode
        reset()
      },
    })
  }

  /** 模态框关闭时组件销毁，不复用上一次选择的文件。 */
  function openEditor(row?: Release) {
    editing.value = row
    showEditor.value = true
  }

  /** 将独立文件和业务字段一并提交，附件标识仅由宿主生成。 */
  async function saveDraft() {
    const form = editor.value
    if (!form?.formRef || saving.value) return
    saving.value = true
    try {
      await form.formRef.validate()
      const draft = form.formModel
      const row = editing.value
      const file = draft.source === 'local' ? draft.file : undefined
      const data = {
        versionName: draft.versionName.trim(), releaseNotes: draft.releaseNotes.trim(),
        minimumVersionCode: draft.minimumVersionCode!, rollout: draft.rollout!,
        externalUrl: draft.source === 'external' ? draft.externalUrl.trim() : '',
      }
      if (row) await result(api.update({ data: { ...data, id: row.id, revision: row.revision }, file }))
      else await result(api.add({ data: { ...data, appCode: appCode.value, platform: draft.platform,
        channel: draft.channel, versionCode: draft.versionCode! }, file }))
      showEditor.value = false
      message.success(row ? '草稿已更新' : '已保存为草稿，上架后客户端可获取')
      if (row) await refresh(page.value)
      else reset()
    } catch (reason) {
      if (!Array.isArray(reason)) report(reason)
    } finally {
      saving.value = false
    }
  }

  /** 明确提示公开范围，下架或删除时沿用打开确认框时的版本修订号。 */
  function change(row: Release, action: Action) {
    const label = { publish: '上架', withdraw: '下架', delete: '删除' }[action]
    const title = platformName(row.platform) + ' ' + row.versionName + '（' + row.versionCode + '）'
    const prompt = {
      publish: '上架后将公开更新说明及下载地址。发布比例 ' + row.rollout + '%，请确认已核对安装包来源。',
      withdraw: '下架后将返回上一个符合条件的版本。已分发的外部地址需要在源站单独撤销。',
      delete: '删除后无法从列表恢复。已经发布过的版本码不能复用。',
    }
    dialog.warning({
      title: label + ' ' + title,
      content: prompt[action],
      positiveText: '确认' + label, negativeText: '取消',
      onPositiveClick: async () => {
        if (saving.value) return false
        saving.value = true
        try {
          await result(api[action]({ data: { id: row.id, revision: row.revision } }))
          message.success('已' + label)
          await refresh(page.value)
        } catch (reason) {
          report(reason)
          return false
        } finally {
          saving.value = false
        }
      },
    })
  }

  /** 扩大覆盖比例，不能让已命中的客户端失去本版本。 */
  async function expand() {
    const row = expanding.value
    if (saving.value || !row || !percent.value || percent.value <= row.rollout) return
    saving.value = true
    try {
      await result(api.expand({ data: { id: row.id, revision: row.revision, rollout: percent.value } }))
      expanding.value = undefined
      message.success('发布范围已更新')
      await refresh(page.value)
    } catch (reason) {
      report(reason)
    } finally {
      saving.value = false
    }
  }

  const columns = computed<DataTableColumns<Release>>(() => {
    const actions = Math.max(
      Number(can('update')) + Number(can('publish')) + Number(can('delete')),
      Number(can('expand')) + Number(can('withdraw')),
    )
    const list: DataTableColumns<Release> = [
      { title: '版本', key: 'versionName', ellipsis: { tooltip: true }, render: row =>
        h(NButton, { text: true, type: 'primary', onClick: () => { detail.value = row } }, () => row.versionName) },
      { title: '版本码', key: 'versionCode' },
      { title: '平台', key: 'platform', render: row => platformName(row.platform) },
      { title: '渠道', key: 'channel', render: row => row.channel === 'stable' ? '正式版' : '测试版' },
      { title: '状态', key: 'status', render: row => h(NTag, {
        size: 'small', bordered: false, type: row.status === 'PUBLISHED' ? 'success' : row.status === 'DRAFT' ? 'warning' : 'default',
      }, () => states.find(item => item.value === row.status)?.label) },
      { title: '发布比例', key: 'rollout', render: row => row.rollout + '%' },
      { title: '下载请求', key: 'downloadCount', render: row => row.externalUrl
        ? h(NText, { depth: 3 }, () => '外链') : Number(row.downloadCount).toLocaleString() },
    ]
    if (actions) list.push({
      title: '操作', key: 'actions', fixed: 'right', width: 24 + 36 * actions,
      render: row => h(NFlex, { size: 6, wrap: false }, () => [
        row.status === 'DRAFT' && can('update') && h(TableAction, {
          label: '编辑草稿', icon: 'pencil', type: 'warning', onClick: () => openEditor(row),
        }),
        row.status !== 'PUBLISHED' && can('publish') && h(TableAction, {
          label: '上架', icon: 'arrow-up-from-line', type: 'success', onClick: () => change(row, 'publish'),
        }),
        row.status === 'PUBLISHED' && row.rollout < 100 && can('expand') && h(TableAction, {
          label: '扩大灰度范围', icon: 'chart-no-axes-column-increasing', type: 'primary',
          onClick: () => { expanding.value = row; percent.value = 100 },
        }),
        row.status === 'PUBLISHED' && can('withdraw') && h(TableAction, {
          label: '下架', icon: 'arrow-down-to-line', type: 'warning', onClick: () => change(row, 'withdraw'),
        }),
        row.status !== 'PUBLISHED' && can('delete') && h(TableAction, {
          label: '删除', icon: 'trash-2', type: 'error', onClick: () => change(row, 'delete'),
        }),
      ]),
    })
    return list
  })

  return {
    can, loading, saving, rows, columns, error, page, size, total, platform, channel, status, keyword,
    refresh, search, reset, appCode, currentApp, applicationOptions, loadingApplications,
    openApplication, showEditor, editing, openEditor,
    saveDraft, detail, integration, expanding, percent, expand,
  }
}
