import type { FormRules } from 'naive-ui'

export const deviceRules: FormRules = {
  assetCode: [
    { required: true, whitespace: true, message: '请输入资产编号', trigger: ['input', 'blur'] },
    { max: 64, message: '资产编号最多 64 个字符', trigger: 'input' },
  ],
  name: [
    { required: true, whitespace: true, message: '请输入设备名称', trigger: ['input', 'blur'] },
    { max: 100, message: '设备名称最多 100 个字符', trigger: 'input' },
  ],
  deptId: { required: true, type: 'string', message: '请选择所属部门', trigger: 'change' },
}
