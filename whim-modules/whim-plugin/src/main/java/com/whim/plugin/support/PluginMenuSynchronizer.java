package com.whim.plugin.support;

import com.whim.core.utils.BeanConvertUtils;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.system.model.dto.permission.SysMenuUpdateDTO;
import com.whim.system.model.entity.SysPermission;
import com.whim.system.service.ISysPermissionService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 按插件目录和操作标识同步系统菜单，角色授权始终绑定原权限。
 */
@Service
@RequiredArgsConstructor
public class PluginMenuSynchronizer {
    private static final String COMPONENT = "plugin/workspace/index";
    private final ISysPermissionService permissions;
    private final PluginLifecycleLock lifecycleLock;
    private final JsonMapper mapper = JsonMapper.builder().build();

    /**
     * 按父子顺序登记目录、页面和按钮，旧包沿用单页工作区。
     *
     * @param plugin 安装记录
     * @param manifest 已核验清单
     * @param enabled 是否启用
     */
    @Transactional(rollbackFor = Exception.class)
    public void updatePluginMenus(InstalledPlugin plugin, JsonNode manifest, boolean enabled) {
        lifecycleLock.lockOrganization();
        String id = plugin.getPluginId();
        Map<String, SysPermission> existing = getMenus(id);
        if (!enabled) {
            retireMenus(existing, false);
            return;
        }
        String base = "/plugins/" + id;
        String prefix = "plugin:" + id + ":";
        String icon = plugin.getIcon() == null ? "package" : plugin.getIcon();
        JsonNode navigation = manifest.path("navigation");
        JsonNode operations = manifest.get("operations");
        // 权限码是授权的身份。更名或交换页面时先在当前事务内释放旧路由，禁止按相同路径继承另一权限的角色。
        List<Long> movedPages = existing.values().stream().filter(node -> node.getMenuType() == 2)
                .filter(node -> manifest.path("pages").properties().stream().noneMatch(page ->
                        node.getPerms().equals(prefix + page.getValue().path("permission").asString())
                                && Objects.equals(node.getPath(), base + "/" + page.getKey())))
                .map(SysPermission::getId).toList();
        if (!movedPages.isEmpty()) {
            permissions.lambdaUpdate().in(SysPermission::getId, movedPages)
                    .set(SysPermission::getPath, null).set(SysPermission::getRouteName, null).update();
        }
        Map<String, Long> buttons = new HashMap<>();
        Set<String> entries = new HashSet<>();
        Long fallback;
        if (manifest.path("pages").isEmpty()) {
            // 纯后端仅登记可独立授权的按钮，不生成空白页面或授予插件管理权限。
            SysPermission management = permissions.getPermissionByCode("system:plugin:page");
            if (management == null) {
                throw new IllegalArgumentException("请先启用插件管理菜单");
            }
            fallback = management.getId();
        } else {
            Map<String, Long> parents = new HashMap<>();
            Long root = 0L;
            if (navigation.has("mount")) {
                String name = navigation.get("mount").asString();
                SysPermission mount = permissions.lambdaQuery().eq(SysPermission::getRouteName, name).one();
                if (mount == null || mount.getMenuType() != 1 || mount.getPluginId() != null
                        || !name.equals(mount.getRouteName()) || mount.getStatus() != 0) {
                    throw new IllegalArgumentException("宿主挂载目录不存在或已停用：" + name);
                }
                root = mount.getId();
            }
            parents.put("", root);
            Map<String, JsonNode> pending = new LinkedHashMap<>();
            navigation.path("directories").properties().forEach(item -> pending.put(item.getKey(), item.getValue()));
            while (!pending.isEmpty()) {
                boolean changed = pending.entrySet().removeIf(item -> {
                    JsonNode node = item.getValue();
                    Long parent = parents.get(node.path("parent").asString(""));
                    if (parent == null) {
                        return false;
                    }
                    Long directory = saveMenu(existing, id, null, base + "/folders/" + item.getKey(), parent, node, "folder");
                    parents.put(item.getKey(), directory);
                    return true;
                });
                if (!changed) {
                    throw new IllegalArgumentException("插件目录存在循环或缺少上级");
                }
            }
            fallback = null;
            for (Map.Entry<String, JsonNode> item : manifest.get("pages").properties()) {
                JsonNode page = item.getValue();
                String code = page.get("permission").asString();
                entries.add(code);
                Long pageId = saveMenu(existing, id, prefix + code, base + "/" + item.getKey(),
                        parents.get(page.path("parent").asString("")), page, icon);
                // 跨页面复用同一操作时只登记一次，不复制权限码。
                page.get("operations").forEach(operation -> buttons.putIfAbsent(operation.asString(), pageId));
            }
        }
        // 页面降为按钮前要移走或删除原有子节点，否则菜单服务会拒绝更改节点类型。
        Map<String, SysPermission> obsoleteButtons = new LinkedHashMap<>();
        existing.entrySet().removeIf(entry -> {
            if (entry.getValue().getMenuType() != 3) {
                return false;
            }
            JsonNode operation = operations.path(entry.getKey().substring(prefix.length()));
            if (!operation.isMissingNode() && !operation.path("transport").asString("").startsWith("public")) {
                return false;
            }
            obsoleteButtons.put(entry.getKey(), entry.getValue());
            return true;
        });
        retireMenus(obsoleteButtons, true);
        List<Map.Entry<String, JsonNode>> remaining = operations.properties().stream()
                .filter(item -> !entries.contains(item.getKey()) && !item.getValue().path("transport").asString("").startsWith("public"))
                .sorted(java.util.Comparator.comparing(item -> {
                    SysPermission previous = existing.get(prefix + item.getKey());
                    return previous != null && previous.getMenuType() == 2;
                })).toList();
        for (Map.Entry<String, JsonNode> item : remaining) {
            Long parent = buttons.getOrDefault(item.getKey(), fallback);
            if (parent == null) {
                throw new IllegalArgumentException("操作未关联任何页面：" + item.getKey());
            }
            saveMenu(existing, id, prefix + item.getKey(), null, parent, item.getValue(), null);
        }
        // 旧版本独有的操作不能在新版本中继续授权。
        retireMenus(existing, true);
    }

    /**
     * 最后一个版本卸载时清理权限及角色关联。
     *
     * @param pluginId 插件标识
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePluginMenus(String pluginId) {
        lifecycleLock.lockOrganization();
        retireMenus(getMenus(pluginId), true);
    }

    /**
     * 合并管理员的展示设置，权限码和工作区路径由包控制。
     *
     * @param existing 尚未复用的旧节点
     * @param id 插件标识
     * @param code 权限码，目录为空
     * @param path 路由，按钮为空
     * @param parent 默认上级
     * @param declaration 节点声明
     * @param icon 默认图标
     * @return 菜单主键
     */
    private Long saveMenu(Map<String, SysPermission> existing, String id, String code, String path,
                          Long parent, JsonNode declaration, String icon) {
        String key = code == null ? path : code;
        SysPermission previous = existing.remove(key);
        SysMenuUpdateDTO menu = previous == null ? new SysMenuUpdateDTO()
                : BeanConvertUtils.convert(previous, SysMenuUpdateDTO.class);
        int type = code == null ? 1 : path == null ? 3 : 2;
        String title = declaration.get("title").asString();
        String symbol = declaration.path("icon").asString(icon);
        int order = declaration.path("sort").asInt(0);
        ObjectNode defaults = mapper.createObjectNode().put("key", key).put("parent", parent)
                .put("title", title).put("icon", symbol).put("sort", order);
        if (previous != null) {
            JsonNode defaultsBeforeUpdate = mapper.readTree(previous.getPluginDefaults());
            // 升级只调整仍与上次登记值一致的属性，管理员的移动和重命名优先。
            if (previous.getMenuType() == type) {
                if (defaultsBeforeUpdate.path("parent").asLong() != previous.getParentId()) {
                    parent = previous.getParentId();
                }
                if (!Objects.equals(defaultsBeforeUpdate.path("icon").asString(null), previous.getIcon())) {
                    symbol = previous.getIcon();
                }
            }
            if (!defaultsBeforeUpdate.path("title").asString().equals(previous.getMenuName())) {
                title = previous.getMenuName();
            }
            if (defaultsBeforeUpdate.path("sort").asInt() != previous.getSort()) {
                order = previous.getSort();
            }
        }
        menu.setParentId(parent);
        menu.setMenuName(title);
        menu.setMenuType(type);
        menu.setPath(path);
        menu.setComponent(type == 2 ? COMPONENT : null);
        menu.setPerms(code);
        menu.setIcon(symbol);
        menu.setSort(order);
        menu.setStatus(0);
        if (path != null && (previous == null || menu.getRouteName() == null || !Objects.equals(path, previous.getPath()))) {
            menu.setRouteName("Plugin" + DigestUtils.sha256Hex(path));
        }
        Long permissionId = menu.getId();
        if (previous == null) {
            permissionId = permissions.addMenu(menu);
        } else {
            permissions.updateMenu(menu);
        }
        if (!permissions.lambdaUpdate().eq(SysPermission::getId, permissionId)
                .set(SysPermission::getPluginId, id).set(SysPermission::getPluginDefaults, defaults.toString()).update()) {
            throw new IllegalStateException("保存插件菜单归属失败");
        }
        return permissionId;
    }

    /**
     * 校验归属并按目录路径或权限码索引。
     *
     * @param id 插件标识
     * @return 已核实的菜单
     */
    private Map<String, SysPermission> getMenus(String id) {
        String prefix = "plugin:" + id + ":";
        String base = "/plugins/" + id;
        List<SysPermission> nodes = permissions.lambdaQuery().eq(SysPermission::getPluginId, id)
                .or().likeRight(SysPermission::getPerms, prefix).list();
        Map<String, SysPermission> result = new LinkedHashMap<>();
        for (SysPermission node : nodes) {
            String key = node.getMenuType() == 1 ? node.getPath() : node.getPerms();
            boolean owned = id.equals(node.getPluginId()) && node.getPluginDefaults() != null
                    && Objects.equals(key, mapper.readTree(node.getPluginDefaults()).path("key").asString(""));
            if (node.getBuiltIn() != 0 || !owned || key == null
                    || (node.getMenuType() == 1 ? !key.startsWith(base + "/folders/") : !key.startsWith(prefix))
                    || node.getMenuType() == 2 && !COMPONENT.equals(node.getComponent())
                    || result.put(key, node) != null) {
                throw new IllegalArgumentException("插件菜单归属或权限已变更，请先检查系统菜单");
            }
        }
        return result;
    }

    /**
     * 自叶节点向上处理，避免连带变更其他业务的菜单。
     *
     * @param nodes 待处理节点
     * @param remove 是否删除并撤销角色授权
     */
    private void retireMenus(Map<String, SysPermission> nodes, boolean remove) {
        while (!nodes.isEmpty()) {
            Set<Long> parents = nodes.values().stream().map(SysPermission::getParentId).collect(Collectors.toSet());
            boolean changed = nodes.values().removeIf(node -> {
                if (parents.contains(node.getId())) {
                    return false;
                }
                if (remove) {
                    // 历史权限码也有唯一索引，解除占用后由系统菜单服务回收角色关联并使会话失效。
                    if (node.getPerms() != null) {
                        permissions.lambdaUpdate().eq(SysPermission::getId, node.getId()).set(SysPermission::getPerms, null).update();
                    }
                    permissions.deleteMenu(node.getId());
                } else if (node.getStatus() == 0) {
                    SysMenuUpdateDTO menu = BeanConvertUtils.convert(node, SysMenuUpdateDTO.class);
                    menu.setStatus(1);
                    permissions.updateMenu(menu);
                }
                return true;
            });
            if (!changed) {
                throw new IllegalArgumentException("插件菜单包含循环关系");
            }
        }
    }
}
