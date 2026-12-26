import type { FormRules } from 'naive-ui'
import { isPasswordLengthValid } from '@/utils/authentication'
import { createPasswordRules } from '@/views/system/user/hooks/rule'

/** 本人改密复用新密码和确认密码规则，原密码按原输入校验。 */
export function createProfilePasswordRules(getPassword: () => string): FormRules {
  return {
    ...createPasswordRules(getPassword),
    oldPassword: [
      { required: true, message: '请输入原密码', trigger: 'blur' },
      {
        trigger: ['blur', 'input'],
        validator: (_, value: string) =>
          !value ||
          isPasswordLengthValid(value) ||
          new Error('原密码不能超过72个字符，且UTF-8长度不超过72字节'),
      },
    ],
  }
}
