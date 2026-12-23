package com.whim.plugin.service.impl;

import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.system.model.dto.permission.SysMenuUpdateDTO;
import com.whim.system.model.entity.SysPermission;
import com.whim.system.service.ISysPermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 为插件页面及操作登记宿主角色可以显式授予的权限码。
 */
@Service
@RequiredArgsConstructor
public class PluginMenuService {
    private final ISysPermissionService permissions;

    /**
     * 建立或恢复插件页面和按钮，停用时关闭页面并保留角色关联。
     *
     * @param plugin 已核验的插件安装信息
     * @param manifest 此次安装的清单
     * @param enabled 插件是否启用
     */
    public void updatePluginMenus(InstalledPlugin plugin, JsonNode manifest, boolean enabled) {
        String pluginId = plugin.getPluginId();
        String prefix = "plugin:" + pluginId + ":";
        JsonNode operations = manifest.get("operations");
        String entry = operations.properties().stream()
                .filter(item -> item.getValue().path("showInMenu").asBoolean(false))
                .map(Map.Entry::getKey).findFirst().orElseThrow(() -> new IllegalArgumentException("插件需要一个页面操作"));
        String path = "/plugins/" + pluginId;
        SysPermission page = permissions.lambdaQuery().eq(SysPermission::getPath, path).one();
        SysMenuUpdateDTO menu = new SysMenuUpdateDTO();
        menu.setMenuType(2);
        menu.setPath(path);
        menu.setComponent("plugin/workspace/index");
        menu.setPerms(prefix + entry);
        menu.setStatus(enabled ? 0 : 1);
        Long parentId;
        if (page == null) {
            if (!enabled) {
                return;
            }
            menu.setParentId(100L);
            menu.setMenuName(manifest.get("name").asString());
            menu.setRouteName("PluginPage" + StringUtils.capitalize(pluginId));
            menu.setIcon(plugin.getIcon() == null ? "package" : plugin.getIcon());
            parentId = permissions.addMenu(menu);
        } else {
            if (!path.equals(page.getPath()) || page.getMenuType() != 2 || page.getBuiltIn() != 0
                    || !menu.getPerms().equals(page.getPerms()) || !menu.getComponent().equals(page.getComponent())) {
                throw new IllegalArgumentException("插件页面路由已被占用或入口操作已改变");
            }
            parentId = page.getId();
            if (!enabled) {
                // 系统菜单按子节点到父节点的顺序停用，保留按钮主键和角色关联供重新启用。
                List<SysPermission> children = permissions.lambdaQuery().eq(SysPermission::getParentId, parentId)
                        .eq(SysPermission::getStatus, 0).list();
                for (SysPermission child : children) {
                    if (child.getPerms() == null || !child.getPerms().startsWith(prefix) || child.getMenuType() != 3) {
                        throw new IllegalArgumentException("插件页面下存在其他菜单，请先调整其归属");
                    }
                    updateButton(child, child.getMenuName(), 1);
                }
            }
            if (!menu.getStatus().equals(page.getStatus())) {
                // 菜单服务执行完整修改，启停时保留管理员配置的层级、路由名和展示属性。
                menu.setId(parentId);
                menu.setParentId(page.getParentId());
                menu.setMenuName(page.getMenuName());
                menu.setRouteName(page.getRouteName());
                menu.setIcon(page.getIcon());
                menu.setParam(page.getParam());
                menu.setSort(page.getSort());
                menu.setVisible(page.getVisible());
                menu.setIsCache(page.getIsCache());
                menu.setRemark(page.getRemark());
                permissions.updateMenu(menu);
            }
        }
        if (enabled) {
            Map<String, SysPermission> buttons = permissions.lambdaQuery().eq(SysPermission::getParentId, parentId)
                    .eq(SysPermission::getMenuType, 3).list().stream().filter(item -> item.getPerms() != null)
                    .collect(Collectors.toMap(SysPermission::getPerms, Function.identity()));
            for (Map.Entry<String, JsonNode> item : operations.properties()) {
                String code = prefix + item.getKey();
                if (item.getKey().equals(entry) || item.getValue().path("transport").asString("").startsWith("public")) {
                    continue;
                }
                String title = item.getValue().get("title").asString();
                SysPermission previous = buttons.remove(code);
                if (previous != null) {
                    if (previous.getStatus() != 0 || !title.equals(previous.getMenuName())) {
                        updateButton(previous, title, 0);
                    }
                    continue;
                }
                SysMenuUpdateDTO button = new SysMenuUpdateDTO();
                button.setParentId(parentId);
                button.setMenuType(3);
                button.setPerms(code);
                button.setMenuName(title);
                permissions.addMenu(button);
            }
            for (SysPermission retired : buttons.values()) {
                if (retired.getPerms().startsWith(prefix) && retired.getStatus() == 0) {
                    updateButton(retired, retired.getMenuName(), 1);
                }
            }
        }
    }

    /**
     * 移除最后一个版本的页面、操作按钮及对应角色授权。
     *
     * @param pluginId 插件标识
     */
    public void deletePluginMenus(String pluginId) {
        String prefix = "plugin:" + pluginId + ":";
        String path = "/plugins/" + pluginId;
        SysPermission page = permissions.lambdaQuery().eq(SysPermission::getPath, path).one();
        // 权限表的排序规则忽略大小写，只处理标识完全一致的插件权限。
        List<SysPermission> owned = permissions.lambdaQuery().likeRight(SysPermission::getPerms, prefix).list()
                .stream().filter(node -> node.getPerms().startsWith(prefix)).toList();
        // 路由名允许管理员调整，归属由工作区路径、组件和下方的权限前缀联合确认。
        boolean hasPluginPage = page != null && path.equals(page.getPath())
                && "plugin/workspace/index".equals(page.getComponent());
        if (owned.isEmpty() && !hasPluginPage) {
            return;
        }
        // 管理员可能移动了按钮或更改了页面用途，不能遗留角色授权或删除其他业务的菜单。
        if (!hasPluginPage || page.getPerms() == null
                || !page.getPerms().startsWith(prefix) || owned.stream().anyMatch(node ->
                        !page.getId().equals(node.getId()) && !page.getId().equals(node.getParentId()))) {
            throw new IllegalArgumentException("插件权限节点已调整，请先恢复插件页面和按钮的归属");
        }
        List<SysPermission> buttons = permissions.lambdaQuery().eq(SysPermission::getParentId, page.getId()).list();
        if (page.getBuiltIn() != 0 || page.getMenuType() != 2 || buttons.stream().anyMatch(button ->
                button.getBuiltIn() != 0 || button.getMenuType() != 3
                        || button.getPerms() == null || !button.getPerms().startsWith(prefix))) {
            throw new IllegalArgumentException("插件页面包含非插件菜单，请先调整菜单归属");
        }
        List<Long> ids = new ArrayList<>(buttons.stream().map(SysPermission::getId).toList());
        ids.add(page.getId());
        // 权限码在历史行中也全局唯一，先释放本插件的权限码，重装后才能重新登记并单独授权。
        permissions.lambdaUpdate().in(SysPermission::getId, ids).set(SysPermission::getPerms, null).update();
        for (Long id : ids) {
            // 子按钮先于页面删除，系统菜单服务按节点主键移除角色关联并在提交后失效会话。
            permissions.deleteMenu(id);
        }
    }

    /**
     * 使用系统菜单服务变更按钮状态，保留角色关联并触发已授权会话刷新。
     *
     * @param existing 已登记的按钮权限
     * @param title 当前操作名称
     * @param status 目标状态
     */
    private void updateButton(SysPermission existing, String title, int status) {
        SysMenuUpdateDTO button = new SysMenuUpdateDTO();
        button.setId(existing.getId());
        button.setParentId(existing.getParentId());
        button.setMenuType(3);
        button.setMenuName(title);
        button.setPerms(existing.getPerms());
        button.setSort(existing.getSort());
        button.setVisible(existing.getVisible());
        button.setRemark(existing.getRemark());
        button.setStatus(status);
        permissions.updateMenu(button);
    }
}
