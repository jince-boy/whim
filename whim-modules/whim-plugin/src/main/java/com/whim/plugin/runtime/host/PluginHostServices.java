package com.whim.plugin.runtime.host;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.model.RoleInfo;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.plugin.runtime.execution.PluginExecution;
import com.whim.plugin.sdk.HostServiceCatalog;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 从可信登录快照提取当前插件操作的身份，仅通过已声明接口调用宿主 Spring 代理。
 */
@Service
@RequiredArgsConstructor
public class PluginHostServices {
    private final AuthenticationContext authentication;
    private final ListableBeanFactory beans;
    private final Map<String, Method> operations = HostServiceCatalog.getOperations();
    private final JsonMapper mapper = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    /**
     * 对当前用户执行精确操作授权，裁剪掉无关角色、权限、菜单和用户资料。
     *
     * @param pluginId 活动插件标识
     * @param operation 已登记的业务操作
     * @return 仅有本次操作的数据范围和身份快照
     */
    public UserInfo getIdentity(String pluginId, String operation) {
        UserInfo user = authentication.getCurrentUserInfo();
        String permission = "plugin:" + pluginId + ":" + operation;
        if (!user.isSuperAdministrator() && !user.getPermissionCodeSet().contains(permission)) {
            throw new AccessDeniedException("当前用户没有执行该插件操作的权限");
        }
        UserInfo snapshot = new UserInfo();
        snapshot.setUserId(user.getUserId());
        snapshot.setDeptId(user.getDeptId());
        snapshot.setSuperAdministrator(user.isSuperAdministrator());
        snapshot.setLoginType(user.getLoginType());
        snapshot.getPermissionCodeSet().add(permission);
        Set<Long> roles = user.getPermissionRoleIds().getOrDefault(permission, Set.of());
        snapshot.getPermissionRoleIds().put(permission, roles);
        for (RoleInfo role : user.getRoleInfoList()) {
            if (roles.contains(role.getRoleId())) {
                // 仅贡献当前权限的角色才能进入数据权限切面，不能合并其他操作的部门范围。
                RoleInfo allowed = new RoleInfo();
                allowed.setRoleId(role.getRoleId());
                allowed.setRoleCode(role.getRoleCode());
                allowed.setDataScope(role.getDataScope());
                snapshot.getRoleInfoList().add(allowed);
                snapshot.getRoleCodeSet().add(allowed.getRoleCode());
                if (user.getRoleDepartmentIds().containsKey(role.getRoleId())) {
                    snapshot.getRoleDepartmentIds().put(role.getRoleId(), user.getRoleDepartmentIds().get(role.getRoleId()));
                }
            }
        }
        return snapshot;
    }

    /**
     * 在当前认证线程按受信契约绑定参数，保留服务代理的数据权限和事务。
     *
     * @param code 已授权的服务操作码
     * @param input 插件提交的参数数组
     * @param digest 由宿主绑定的活动版本摘要
     * @return 已批准的返回值
     * @throws IOException 服务未公开或请求不符合契约
     */
    public Object invoke(String code, JsonNode input, String digest) throws IOException {
        // 过期的插件请求不能再触发新的宿主业务写入。
        PluginExecution.checkRequestDeadline();
        if (!authentication.isLogin()) {
            throw new AccessDeniedException("插件访问宿主服务需要有效登录身份");
        }
        if ("session.safe".equals(code) && input.isString() && input.asString().length() <= 100) {
            return authentication.isSafe(input.asString());
        }
        Method method = operations.get(code);
        if (method == null || !input.isArray() || input.size() != method.getParameterCount()) {
            throw new IOException("未公开的插件服务或参数数量不正确");
        }
        // 只按宿主侧声明的具体类型反序列化，不接收类名、Bean 名或任意调用表达式。
        Type[] types = method.getGenericParameterTypes();
        Object[] arguments = new Object[types.length];
        for (int index = 0; index < types.length; index++) {
            arguments[index] = mapper.treeToValue(input.get(index), mapper.constructType(types[index]));
        }
        Object service = beans.getBean(method.getDeclaringClass());
        try {
            Object value = ScopedValue.where(PluginResourceService.DIGEST, digest)
                    .call(() -> method.invoke(service, arguments));
            return value == null ? mapper.nullNode() : value;
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            throw new IOException("宿主服务执行失败");
        } catch (ReflectiveOperationException exception) {
            throw new IOException("宿主服务接口不可访问", exception);
        }
    }
}
