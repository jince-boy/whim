# 组织目录 0.3.0

这个示例使用 API 3、Java SDK 与 Vue SDK 0.3.0。可把整个目录复制到独立工程。后端依赖宿主公开的 `OrganizationService`，前端沿用宿主的主题、表格、弹窗和请求鉴权。

- `page` 需要 `organization.read`，只显示当前操作者有权查看的部门。
- 个人备忘按需授予 `plugin.storage` 和对应的操作权限。拒绝存储能力后仍可使用组织目录。
- [NoteService](backend/src/main/java/example/whim/organization/service/NoteService.java) 通过 MyBatis-Plus 维护 `plugin_organization_directory_note`。宿主限制创建人和角色范围，修改与删除按原版本号校验。

参阅 [构建和部署](../../../whim-framework/whim-plugin-sdk/docs/package.md)。后端独立编译，在 `frontend` 中运行 `npm run build` 和 `npm run package`。测试真实账号和数据范围需要接入已部署的开发宿主。
