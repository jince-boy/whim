package com.whim.controller.system;

import cn.dev33.satoken.annotation.SaIgnore;
import com.whim.log.annotation.Log;
import com.whim.log.enums.LogType;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.satoken.annotation.SystemCheckLogin;
import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.system.model.dto.security.SecurityBanCreateDTO;
import com.whim.system.model.dto.security.SecurityBanQueryDTO;
import com.whim.system.model.dto.security.SecurityBanReleaseDTO;
import com.whim.system.model.dto.security.SecurityEventQueryDTO;
import com.whim.system.model.dto.security.SecurityPolicyUpdateDTO;
import com.whim.system.model.vo.security.SecurityBanVO;
import com.whim.system.model.vo.security.SecurityEventVO;
import com.whim.system.model.vo.security.SecurityPolicyOptionVO;
import com.whim.system.model.vo.security.SecurityPolicyVO;
import com.whim.system.service.ISecurityBanService;
import com.whim.system.service.ISecurityEventService;
import com.whim.system.service.ISecurityPolicyService;
import com.whim.web.model.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 系统级安全策略、事件和封禁管理入口。
 */
@RestController
@RequiredArgsConstructor
@SystemCheckLogin
@RequestMapping("/system/security")
public class SecurityManagementController {
    private final ISecurityPolicyService policyService;
    private final ISecurityEventService eventService;
    private final ISecurityBanService banService;

    /**
     * 向静态资源服务器确认当前来源 IP 已通过全站访问检查。
     */
    @SaIgnore
    @GetMapping("/ban/checkAccess")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void checkIpAccess() {
        // 全局过滤器已检查本次请求，网关只消费 HTTP 状态码。
    }

    /**
     * 查询防护策略。
     *
     * @return 查询防护策略结果
     */
    @GetMapping("/policy/list")
    @SystemCheckPermission("system:securityPolicy:page")
    public Result<List<SecurityPolicyVO>> getSecurityPolicies() {
        return Result.success("查询成功", policyService.getSecurityPolicies());
    }

    /**
     * 查询安全事件筛选所用的策略编码和名称，包含已停用的策略。
     *
     * @return 按策略编号排列的选项
     */
    @GetMapping("/event/ruleOptions")
    @SystemCheckPermission("system:securityEvent:page")
    public Result<List<SecurityPolicyOptionVO>> getSecurityEventRuleOptions() {
        return Result.success("查询成功", policyService.getSecurityPolicyOptions());
    }

    /**
     * 修改防护策略。
     *
     * @param parameter 策略修改参数
     * @return 操作结果
     */
    @PutMapping("/policy/update")
    @SystemCheckPermission("system:securityPolicy:update")
    @Log(title = "修改防护策略", type = LogType.UPDATE)
    public Result<Void> updateSecurityPolicy(@RequestBody @Valid SecurityPolicyUpdateDTO parameter) {
        policyService.updateSecurityPolicy(parameter);
        return Result.success("操作成功");
    }

    /**
     * 查询安全事件。
     *
     * @param parameter 事件筛选及分页条件
     * @return 查询安全事件结果
     */
    @GetMapping("/event/page")
    @SystemCheckPermission("system:securityEvent:page")
    public Result<PageDataVO<SecurityEventVO>> getSecurityEventPage(@Valid SecurityEventQueryDTO parameter) {
        return Result.success("查询成功", eventService.getSecurityEventPage(parameter));
    }

    /**
     * 清空窗口已结束且没有生效处置的安全事件历史。
     *
     * @return 清理结果
     */
    @DeleteMapping("/event/clean")
    @SystemCheckPermission("system:securityEvent:clean")
    @Log(title = "清空安全事件历史", type = LogType.CLEAN)
    public Result<Void> clearSecurityEventHistory() {
        return Result.success(eventService.clearSecurityEventHistory() ? "已清空符合条件的安全事件" : "暂无可清理的安全事件");
    }

    /**
     * 查询封禁记录。
     *
     * @param parameter 封禁筛选及分页条件
     * @return 查询封禁记录结果
     */
    @GetMapping("/ban/page")
    @SystemCheckPermission("system:securityBan:page")
    public Result<PageDataVO<SecurityBanVO>> getSecurityBanPage(@Valid SecurityBanQueryDTO parameter) {
        return Result.success("查询成功", banService.getSecurityBanPage(parameter));
    }

    /**
     * 按指定期限或永久封禁来源 IP。
     *
     * @param parameter 封禁地址、期限和原因
     * @return 操作结果
     */
    @PostMapping("/ban/add")
    @SystemCheckPermission("system:securityBan:create")
    @Log(title = "手动封禁", type = LogType.INSERT)
    public Result<Void> addManualBan(@RequestBody @Valid SecurityBanCreateDTO parameter) {
        banService.addManualBan(parameter);
        return Result.success("操作成功");
    }

    /**
     * 提前解封。
     *
     * @param parameter 解封编号和原因
     * @return 操作结果
     */
    @PutMapping("/ban/release")
    @SystemCheckPermission("system:securityBan:release")
    @Log(title = "提前解封", type = LogType.UPDATE)
    public Result<Void> releaseSecurityBan(@RequestBody @Valid SecurityBanReleaseDTO parameter) {
        banService.releaseSecurityBan(parameter);
        return Result.success("操作成功");
    }

    /**
     * 清空已到期或已提前解封的封禁历史。
     *
     * @return 清理结果
     */
    @DeleteMapping("/ban/clean")
    @SystemCheckPermission("system:securityBan:clean")
    @Log(title = "清空封禁历史", type = LogType.CLEAN)
    public Result<Void> clearSecurityBanHistory() {
        return Result.success(banService.clearSecurityBanHistory() ? "已清空符合条件的封禁记录" : "暂无可清理的封禁记录");
    }
}
