-- 统一使用滑块拼图。保留旧规则和字典供安全事件回溯，停用旧版本的增强状态。
UPDATE sys_security_policy
SET enabled = FALSE, revision = revision + 1, rule_name = '登录异常增强验证（历史）'
WHERE rule_code = 'CAPTCHA_RISK' AND deleted = 0;
