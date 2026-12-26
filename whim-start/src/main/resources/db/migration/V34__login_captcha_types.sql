-- 登录验证方式由系统配置维护，沿用独立的登录验证码总开关。
INSERT INTO sys_config (id, config_name, config_key, value_type, config_value, remark, built_in)
VALUES (6, '登录验证方式', 'system.captcha.types', 'TEXT', 'SLIDER,ROTATE,CONCAT,WORD_CLICK,ICON_CLICK',
        '单选固定题型，多选随机出题。仅在登录验证码开启时生效。', 1);

INSERT INTO sys_dict_type (id, name, type, remark)
VALUES (2620, '登录验证方式', 'sys_captcha_type', '登录验证码允许随机签发的题型');

INSERT INTO sys_dict_data (id, type, value, label, list_class, sort)
VALUES (26200, 'sys_captcha_type', 'SLIDER', '滑块拼图', 'info', 0),
       (26201, 'sys_captcha_type', 'ROTATE', '旋转对齐', 'info', 1),
       (26202, 'sys_captcha_type', 'CONCAT', '滑动还原', 'info', 2),
       (26203, 'sys_captcha_type', 'WORD_CLICK', '文字点选', 'info', 3),
       (26204, 'sys_captcha_type', 'ICON_CLICK', '图标点选', 'info', 4);
