/** 手机验证器和绑定时发放的恢复码使用不同的输入格式。 */
export const authenticatorCodePattern = /^[0-9]{6}$/
export const recoveryCodePattern = /^[0-9a-f]{32}$/i

/** 登录时强制绑定和个人资料主动绑定共用同一套扫码参数。 */
export function getEnrollmentUri(username: string, secret: string) {
  return `otpauth://totp/Whim:${encodeURIComponent(username)}?secret=${secret}&issuer=Whim&algorithm=SHA1&digits=6&period=30`
}

const utf8 = new TextEncoder()

/** 与后端 BCrypt 相同，按原密码编码后的字节数校验。 */
export function isPasswordLengthValid(password: string) {
  return password.length <= 72 && utf8.encode(password).length <= 72
}

/** 登录、用户管理和首次改密采用相同的字符规则。 */
export function validatePassword(password: string) {
  return password.length >= 8 && !/\s/u.test(password) && isPasswordLengthValid(password)
    ? true
    : new Error('密码需为8～72个字符，不含空白，且UTF-8长度不超过72字节')
}
