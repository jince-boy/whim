-- 旧安装接口没有渠道字段。逐一核对历史 catalog.json 和当期 ZIP，仅迁移精确匹配的官方版本。
ALTER TABLE installed_plugin
    ADD COLUMN install_source VARCHAR(12) NOT NULL DEFAULT 'local' COMMENT '安装渠道 market 官方市场，local 本地第三方';

UPDATE installed_plugin
SET install_source = 'market'
WHERE plugin_id = 'appPackage' AND (
      (version = '4.0.3' AND sha256 = '7a16b2dd3d6e18cfe7e87b3fabe62c3144aa5600b6817b320f55d7230a14d4f0')
      OR (version = '4.0.2' AND sha256 = '5bbe12882431a055a7f90304b0b41c9f177e88ef913c2705c92b53f5e433b318')
      OR (version = '4.0.1' AND sha256 = '283c5b3debbdbc4686f16562452d8bf7108abcf9bcfd88ca516a3f5702d1651f')
      OR (version = '3.0.0' AND sha256 = '945abb3b16ebdd5e86e85258210954597022fc4726d736629fb9331a2a19753b')
      OR (version = '2.0.0' AND sha256 = '991a1f9f6596e91bafaaea496cf2aef9c92e18ec66da78da9aabb4901cb29e24')
      OR (version = '1.1.0' AND sha256 = '4244b03c99edc10b5babc5e5ddedd9456c903ec88c59456e4b134422b897a3e2')
  );

-- 沙箱时代的同意不能授权在管理后台和主 JVM 执行代码。保留历史记录、业务表及权限选择。
UPDATE plugin_risk_consent SET deleted = id
WHERE deleted = 0 AND EXISTS (
    SELECT 1 FROM installed_plugin installed
    WHERE installed.id = plugin_risk_consent.installation_id
      AND installed.install_source = 'local' AND installed.package_kind = 'java'
);

-- 4.0.1 仍使用 HTML 入口，须升级后才能加载。与普通停用一致，关闭页面与按钮，保留角色关联以便管理员重新启用。
UPDATE sys_permission SET status = 1
WHERE deleted = 0 AND status = 0 AND (component = 'plugin/workspace/index' OR menu_type = 3)
  AND EXISTS (
    SELECT 1 FROM installed_plugin installed
    WHERE installed.deleted = 0 AND installed.enabled = 1
      AND installed.package_kind = 'java'
      AND (installed.install_source = 'local'
           OR installed.sha256 = '283c5b3debbdbc4686f16562452d8bf7108abcf9bcfd88ca516a3f5702d1651f')
      AND sys_permission.perms LIKE CONCAT('plugin:', installed.plugin_id, ':%')
);

UPDATE installed_plugin
SET saved_grants = runtime_grants, runtime_grants = '[]', granted_capability_count = 0,
    enabled = 0, active_plugin_id = NULL, runtime_page = NULL,
    runtime_error = CASE WHEN install_source = 'market' THEN '旧版 HTML 入口需要从插件市场升级到 Vue 模块版本'
                         ELSE '运行方式已变化，请重新确认第三方插件风险并启用' END
WHERE deleted = 0 AND enabled = 1 AND package_kind = 'java'
  AND (install_source = 'local'
       OR sha256 = '283c5b3debbdbc4686f16562452d8bf7108abcf9bcfd88ca516a3f5702d1651f');
