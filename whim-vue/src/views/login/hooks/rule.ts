import type { FormRules } from 'naive-ui'
import { validatePassword } from '@/utils/authentication'

export const loginRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 32, message: '用户名长度在3到32个字符', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    {
      trigger: 'blur',
      validator: (_, value: string) => !value || validatePassword(value),
    },
  ],
}
