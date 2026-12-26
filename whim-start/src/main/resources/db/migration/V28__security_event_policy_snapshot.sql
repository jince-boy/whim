-- 记录首次命中时的配置和本轮实际采用的时长。历史事件不使用现行策略回填。
ALTER TABLE sys_security_event
    ADD COLUMN window_seconds INT NULL COMMENT '命中时的统计窗口秒数',
    ADD COLUMN trigger_count INT NULL COMMENT '命中时的触发阈值',
    ADD COLUMN duration_minutes INT NULL COMMENT '本轮处置时长，含逐级延长',
    ADD COLUMN rate_per_minute INT NULL COMMENT '限流期间每分钟请求配额',
    ADD COLUMN challenge_length INT NULL COMMENT '增强图形验证码位数';
