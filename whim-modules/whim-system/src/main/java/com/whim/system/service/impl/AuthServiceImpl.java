package com.whim.system.service.impl;

import com.baomidou.lock.annotation.Lock4j;
import com.whim.authenticator.recovery.RecoveryCodes;
import com.whim.authenticator.totp.TotpCredential;
import com.whim.authenticator.totp.TotpVerificationService;
import com.whim.captcha.CaptchaService;
import com.whim.captcha.CaptchaType;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.AuthenticationSession;
import com.whim.core.auth.InitialPasswordFile;
import com.whim.core.auth.constants.AuthUserType;
import com.whim.core.auth.model.OnlineSessionInfo;
import com.whim.core.auth.model.PostInfo;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.config.properties.LoginSecurityProperties;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ExpiredEnrollmentException;
import com.whim.core.exception.LoginCodeMismatchException;
import com.whim.core.exception.ServiceException;
import com.whim.core.exception.TooManyRequestsException;
import com.whim.core.exception.UserDisableException;
import com.whim.core.exception.UserNotFoundException;
import com.whim.core.exception.UserPasswordNotMatchException;
import com.whim.core.utils.BCryptUtils;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.core.utils.IPUtils;
import com.whim.core.utils.IdUtils;
import com.whim.core.utils.SpringUtils;
import com.whim.log.enums.LogStatus;
import com.whim.log.publisher.LoginLogPublisher;
import com.whim.redis.utils.RedisUtils;
import com.whim.system.model.dto.auth.AuthLoginDTO;
import com.whim.system.model.dto.auth.AuthPasswordUpdateDTO;
import com.whim.system.model.dto.auth.AuthProfileUpdateDTO;
import com.whim.system.model.dto.auth.TwoFactorConfirmDTO;
import com.whim.system.model.dto.auth.TwoFactorDisableDTO;
import com.whim.system.model.dto.auth.TwoFactorLoginDTO;
import com.whim.system.model.dto.auth.TwoFactorSetupDTO;
import com.whim.system.model.dto.security.LoginPolicyResultDTO;
import com.whim.system.model.dto.user.SysUserTwoFactorResetDTO;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.entity.SysUser;
import com.whim.system.model.entity.SysUserTwoFactor;
import com.whim.system.model.enums.SysUserStatus;
import com.whim.system.model.vo.auth.AuthUserVO;
import com.whim.system.model.vo.auth.LoginCaptchaVO;
import com.whim.system.model.vo.auth.LoginResultVO;
import com.whim.system.model.vo.auth.LoginSessionVO;
import com.whim.system.model.vo.auth.TwoFactorSetupVO;
import com.whim.system.service.IAuthService;
import com.whim.system.service.ISecurityBanService;
import com.whim.system.service.ISecurityEventService;
import com.whim.system.service.ISecurityPolicyService;
import com.whim.system.service.ISysConfigService;
import com.whim.system.service.ISysNoticeService;
import com.whim.system.service.ISysUserService;
import com.whim.system.service.ISysUserTwoFactorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.redisson.api.RateType;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/07/03
 * @description 系统账号登录防护、验证器绑定与恢复、个人资料和会话管理。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AuthServiceImpl implements IAuthService, SmartInitializingSingleton {

    private static final String LOGIN_CAPTCHA_SCENE = "systemLogin";
    private static final String TWO_FACTOR_LOGIN_PREFIX = "auth:twoFactorLogin:";
    private static final String CHANGE_PASSWORD = "PASSWORD";
    private static final String ENROLL_AUTHENTICATOR = "ENROLL";
    private static final String CHALLENGE_EXPIRED = "登录验证已过期，请返回密码登录";
    // 只生成一次，未知账号与真实账号执行同等成本的密码校验。
    private static final String UNKNOWN_USER_PASSWORD_HASH = BCryptUtils.encode(IdUtils.uuid32());

    private final ISysUserService sysUserService;
    private final ISysUserTwoFactorService userTwoFactorService;
    private final ISysConfigService configService;
    private final ISysNoticeService noticeService;
    private final ISecurityPolicyService securityPolicyService;
    private final ISecurityEventService securityEventService;
    private final ISecurityBanService securityBanService;
    private final AuthenticationContext authenticationContext;
    private final AuthenticationSession authenticationSession;
    private final LoginSecurityProperties securityProperties;
    private final InitialPasswordFile initialPasswordFile;
    private final LoginLogPublisher loginLogPublisher;
    private final TotpVerificationService totpVerification;
    private final CaptchaService captchaService;
    private final PlatformTransactionManager transactionManager;

    /**
     * 查询当前账号资料，并刷新部门、岗位、角色及完整授权快照。
     *
     * @return 当前登录用户信息
     */
    @Override
    public AuthUserVO getUserInfo() {
        SysUser user = getCurrentActiveUser();
        UserInfo userInfo = sysUserService.getUserAuthorizationSnapshot(user);
        authenticationSession.updateUserInfo(userInfo);
        AuthUserVO result = BeanConvertUtils.convert(userInfo, AuthUserVO.class);
        // 个人资料只返回给当前账号，不向公共认证快照加入联系方式或重复查询组织信息。
        result.setPhone(user.getPhone());
        result.setEmail(user.getEmail());
        result.setGender(user.getGender());
        result.setDeptName(userInfo.getDepartmentInfo() == null ? null : userInfo.getDepartmentInfo().getDeptName());
        result.setPostNames(userInfo.getPostInfoList().stream().map(PostInfo::getPostName).toList());
        return result;
    }

    /**
     * 将本人当前会话置顶，其余会话按最近活动时间排列。
     *
     * @return 个人登录会话列表
     */
    @Override
    public List<LoginSessionVO> getLoginSessions() {
        List<OnlineSessionInfo> sessions = authenticationSession.getCurrentUserSessions().stream()
                .sorted(Comparator.comparing(OnlineSessionInfo::isCurrent).reversed()
                        .thenComparing(OnlineSessionInfo::getLastActiveTime, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(OnlineSessionInfo::getSessionId))
                .toList();
        return BeanConvertUtils.convertList(sessions, LoginSessionVO.class);
    }

    /**
     * 查询当前登录用户是否已完成绑定。
     *
     * @return 是否已启用两步验证
     */
    @Override
    public boolean isTwoFactorEnabled() {
        return getTwoFactorBindingId(authenticationContext.getUserId()) != null;
    }

    /**
     * 修改当前登录用户的个人资料，并返回更新后的资料与当前会话信息。
     *
     * @param parameter 允许本人维护的个人资料
     * @return 更新后的当前用户信息
     */
    @Override
    @Lock4j(name = "system:organization")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AuthUserVO updateUserProfile(AuthProfileUpdateDTO parameter) {
        SysUser originalUser = getCurrentActiveUser();
        SysUser user = BeanConvertUtils.convert(parameter, SysUser.class);
        user.setId(originalUser.getId());
        user.setAvatar(parameter.getAvatar() == null ? null : parameter.getAvatar().replace("&#61;", "="));
        // 部门和备注配置了ALWAYS更新策略，必须保留原值；共用组织锁避免覆盖管理员并发修改。
        user.setDeptId(originalUser.getDeptId());
        user.setRemark(originalUser.getRemark());
        // 传入实体让元对象处理器自动填写修改人和修改时间，不接收或手动填写审计字段。
        if (!sysUserService.updateById(user)) {
            throw new ServiceException("保存个人资料失败");
        }
        // 单表更新已提交后才刷新当前令牌快照，避免事务回滚时会话保留未提交的姓名或头像。
        return getUserInfo();
    }

    /**
     * 校验原密码后修改本人密码，提交成功后使本人全部登录会话失效。
     *
     * @param parameter 原密码和新密码
     */
    @Override
    @Lock4j(name = "system:organization")
    @Transactional(rollbackFor = Exception.class)
    public void updateUserPassword(AuthPasswordUpdateDTO parameter) {
        Long userId = authenticationContext.getUserId();
        // 按账号限制原密码验证频率，避免切换客户端地址后反复猜测密码。
        if (RedisUtils.rateLimiter("auth:passwordUpdate:" + userId, RateType.OVERALL, 5, 60, 120) < 0) {
            throw new TooManyRequestsException("密码修改操作过于频繁，请稍后重试");
        }
        SysUser user = getCurrentActiveUser();
        // 原密码输错属于本次提交错误，不使用会触发前端退出登录的认证异常。
        if (!BCryptUtils.matches(parameter.getOldPassword(), user.getPassword())) {
            throw new IllegalArgumentException("原密码不正确");
        }
        if (parameter.getOldPassword().equals(parameter.getNewPassword())) {
            throw new IllegalArgumentException("新密码不能与原密码相同");
        }
        // 身份校验已读取完整记录，只修改密码，保留所有允许清空的资料和组织字段。
        user.setPassword(BCryptUtils.encode(parameter.getNewPassword()));
        if (!sysUserService.updateById(user)) {
            throw new ServiceException("修改密码失败");
        }
        noticeService.addSystemMessages(Set.of(userId), "登录密码已修改", "你的登录密码已修改，旧密码已失效。");
        securityPolicyService.clearAccountRestrictionsAfterCommit(user.getUsername());
        // 密码修改与管理员重置保持一致：事务成功后失效全部旧会话，回滚不影响登录。
        authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(userId));
    }

    /**
     * 查询验证码开关，启用时签发与客户端地址绑定的行为验证码。
     *
     * @param clientAddress 客户端地址
     * @return 验证码开关状态，启用时包含行为验证码及其有效期
     */
    @Override
    public LoginCaptchaVO createCaptcha(String clientAddress) {
        // 先检查已触发的验证码限制，再扣减持续签发和短时刷新配额。
        Map<String, SysSecurityPolicy> policies = securityPolicyService.getEnabledSecurityPoliciesByRuleCodes(
                List.of("CAPTCHA_RATE", "CAPTCHA_BURST_RATE", "CAPTCHA_FAILURE"));
        applyLoginPolicy(policies.get("CAPTCHA_FAILURE"), clientAddress, null, false);
        for (SysSecurityPolicy policy : policies.values()) {
            if (policy.getRuleCode().endsWith("_RATE")) {
                applyLoginPolicy(policy, clientAddress, null, true);
            }
        }
        LoginCaptchaVO result = new LoginCaptchaVO();
        List<CaptchaType> types = configService.getLoginCaptchaTypes();
        result.setEnabled(!types.isEmpty());
        if (result.isEnabled()) {
            result.setPuzzle(captchaService.createCaptcha(LOGIN_CAPTCHA_SCENE, clientAddress, types));
        }
        return result;
    }

    /**
     * 校验登录凭据，对外统一提示用户名或密码错误，在登录日志中保留具体原因。
     *
     * @param loginDTO 登录参数
     * @return 登录结果
     */
    @Override
    public LoginResultVO login(AuthLoginDTO loginDTO) {
        String address = IPUtils.getClientIpAddress();
        String loginName = loginDTO.getUsername();
        // 入口限流与后续失败统计共用同一份策略，按策略编号降序决定拒绝顺序。
        Map<String, SysSecurityPolicy> policies = securityPolicyService.getEnabledSecurityPoliciesByRuleCodes(
                List.of("LOGIN_RATE", "LOGIN_NAME_RATE", "MULTI_FAILURE", "ACCOUNT_FAILURE", "CAPTCHA_FAILURE"));
        for (SysSecurityPolicy policy : policies.values()) {
            switch (policy.getRuleCode()) {
                case "LOGIN_RATE", "LOGIN_NAME_RATE" -> applyLoginPolicy(policy, address, loginName, true);
                case "CAPTCHA_FAILURE", "MULTI_FAILURE" -> applyLoginPolicy(policy, address, loginName, false);
            }
        }

        String failureReason = "认证服务异常";
        Long failedUserId = null;
        try {
            String captchaError = getCaptchaError(loginDTO, address, policies.get("CAPTCHA_FAILURE"));
            if (captchaError != null) {
                failureReason = captchaError;
                throw new IllegalArgumentException(captchaError);
            }
            SysUser user = sysUserService.getByUsername(loginName);
            // 已知账号以数据库中的名称统计。已有处置拦截的请求不再记录密码失败。
            String username = user == null ? loginName : user.getUsername();
            try {
                applyLoginPolicy(policies.get("ACCOUNT_FAILURE"), address, username, false);
            } catch (TooManyRequestsException exception) {
                failureReason = null;
                throw exception;
            }
            // 未知账号同样执行一次 BCrypt 校验，避免通过响应耗时判断账号是否存在。
            String passwordHash = user == null ? UNKNOWN_USER_PASSWORD_HASH : user.getPassword();
            if (!BCryptUtils.matches(loginDTO.getPassword(), passwordHash) || user == null) {
                failedUserId = user == null ? null : user.getId();
                failureReason = user == null ? "用户名不存在" : "密码错误";
                addCredentialFailure(policies, address, username);
                throw new UserPasswordNotMatchException("用户名或密码错误");
            }
            if (SysUserStatus.DISABLED.matches(user.getStatus())) {
                failureReason = "账号已停用";
                throw new UserDisableException("用户被封禁");
            }

            // 密码计算不占用事务连接。签发前以行锁下的最新凭据决定下一步。
            return executeLogin(user.getId(), current -> {
                if (!current.getPassword().equals(passwordHash)) {
                    throw new IllegalArgumentException("密码已变更，请重新登录");
                }
                Long bindingId = getTwoFactorBindingId(current.getId());
                // 已绑定的账号必须先核验原验证器，再允许首次改密。
                if (bindingId != null) {
                    return issueLoginChallenge(current, bindingId, address, null);
                }
                if (Boolean.TRUE.equals(current.getInitialPassword())) {
                    return issueLoginChallenge(current, null, address, CHANGE_PASSWORD);
                }
                if (requiresEnrollment(current)) {
                    return issueLoginChallenge(current, null, address, ENROLL_AUTHENTICATOR);
                }
                return completeLogin(current, loginName, address, "登录成功");
            });
        } catch (RuntimeException exception) {
            if (failureReason != null) {
                loginLogPublisher.publishLoginLog(loginName, address, LogStatus.FAILURE, failureReason, failedUserId);
            }
            throw exception;
        }
    }

    /**
     * 核验短时登录凭证，按服务端指定的步骤完成首次改密、验证器绑定、登录或找回。
     *
     * @param parameter 挑战编号及新密码、动态码或恢复码之一
     * @return 后续验证要求、步骤完成状态或正式登录结果
     */
    @Override
    public LoginResultVO verifyLogin(TwoFactorLoginDTO parameter) {
        String address = IPUtils.getClientIpAddress();
        String challengeKey = TWO_FACTOR_LOGIN_PREFIX + parameter.getChallengeId() + ":" + address;
        Map<String, String> challenge = RedisUtils.getCacheObject(challengeKey);
        if (challenge == null) {
            throw new IllegalArgumentException(CHALLENGE_EXPIRED);
        }

        Long userId = Long.valueOf(challenge.get("userId"));
        Map<String, SysSecurityPolicy> policies = securityPolicyService.getEnabledSecurityPoliciesByRuleCodes(
                List.of("TWO_FACTOR_RATE", "MULTI_FAILURE", "ACCOUNT_FAILURE"));
        applyLoginPolicy(policies.get("TWO_FACTOR_RATE"), address, userId.toString(), true);
        try {
            return executeLogin(userId, user -> {
                applyLoginPolicy(policies.get("ACCOUNT_FAILURE"), address, user.getUsername(), false);
                try {
                    return authenticateChallenge(user, parameter, challengeKey, challenge, address);
                } catch (LoginCodeMismatchException mismatch) {
                    // 只为真实的凭据错误记录失败提醒，使用行锁内核实的账号名。
                    throw new LoginCodeMismatchException(user.getUsername(), mismatch);
                } catch (RuntimeException exception) {
                    String reason = switch (exception) {
                        case ExpiredEnrollmentException ignored -> "绑定申请已失效";
                        default -> CHANGE_PASSWORD.equals(challenge.get("purpose")) ? "首次设置密码失败" : "两步验证失败";
                    };
                    loginLogPublisher.publishLoginLog(user.getUsername(), address, LogStatus.FAILURE, reason);
                    throw exception;
                }
            });
        } catch (LoginCodeMismatchException exception) {
            // 先释放账号行锁，再统计凭据错误，避免安全事件的独立事务等待登录事务。
            loginLogPublisher.publishLoginLog(exception.getUsername(), address, LogStatus.FAILURE, "两步验证失败", userId);
            addCredentialFailure(policies, address, exception.getUsername());
            throw exception;
        }
    }

    /**
     * 验证当前密码后准备密钥及一次性恢复码，尚未改变登录要求。
     *
     * @param parameter 本人当前密码
     * @return 仅显示一次的绑定资料
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public TwoFactorSetupVO startTwoFactorSetup(TwoFactorSetupDTO parameter) {
        Long userId = authenticationContext.getUserId();
        limitTwoFactorAttempts(userId);
        SysUser user = lockActiveUserWithPassword(userId, parameter.getPassword());
        if (getTwoFactorBindingId(userId) != null) {
            throw new IllegalArgumentException("两步验证已开启");
        }
        return createEnrollment(user);
    }

    /**
     * 验证首次动态码，提交绑定后使旧会话失效。
     *
     * @param parameter 本次绑定凭证和首次动态码
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void enableTwoFactor(TwoFactorConfirmDTO parameter) {
        Long userId = authenticationContext.getUserId();
        limitTwoFactorAttempts(userId);
        SysUser user = lockActiveUser(userId);
        if (getTwoFactorBindingId(userId) != null) {
            throw new IllegalArgumentException("两步验证已开启");
        }
        TotpCredential credential = totpVerification.verifyEnrollment(
                userId, user.getPassword(), parameter.getSetupId(), parameter.getCode());
        saveEnrollment(userId, credential);
    }

    /**
     * 核验当前密码和第二因素，关闭本人的两步验证。
     *
     * @param parameter 当前密码及动态码或恢复码
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void disableTwoFactor(TwoFactorDisableDTO parameter) {
        Long userId = authenticationContext.getUserId();
        limitTwoFactorAttempts(userId);
        lockActiveUserWithPassword(userId, parameter.getPassword());
        SysUserTwoFactor binding = getTwoFactorBinding(userId);
        if (binding == null) {
            throw new IllegalArgumentException("两步验证尚未开启");
        }
        boolean usedRecoveryCode = verifySecondFactor(binding, parameter.getCode()).isEmpty();
        removeTwoFactorBinding(binding);
        String content = usedRecoveryCode ? "你已使用恢复码关闭两步验证，原验证器绑定已解除。" : "你已关闭两步验证，原验证器绑定已解除。";
        noticeService.addSystemMessages(Set.of(userId), "已关闭两步验证", content);
    }

    /**
     * 核验超级管理员身份及本人密码，解除其他用户的指定验证器绑定。
     *
     * @param parameter 目标用户、预期绑定及操作者当前密码
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void resetUserTwoFactor(SysUserTwoFactorResetDTO parameter) {
        // 身份来自服务端登录快照，角色权限不能授予此恢复能力。
        if (!authenticationContext.isSuperAdministrator()) {
            throw new AccessDeniedException("仅超级管理员可以重置用户的两步验证");
        }
        Long operatorId = authenticationContext.getUserId();
        if (operatorId.equals(parameter.getId())) {
            throw new IllegalArgumentException("请在个人信息页管理本人的两步验证");
        }
        limitTwoFactorAttempts(operatorId);
        SysUser operator = sysUserService.lambdaQuery().select(SysUser::getStatus, SysUser::getPassword)
                .eq(SysUser::getId, operatorId).one();
        if (operator == null || SysUserStatus.DISABLED.matches(operator.getStatus())) {
            throw new AccessDeniedException("当前账号不能执行两步验证重置");
        }
        if (!BCryptUtils.matches(parameter.getCurrentPassword(), operator.getPassword())) {
            throw new IllegalArgumentException("超级管理员的当前密码不正确");
        }
        // 与本人绑定、登录共用用户行锁；停用的目标也可解除绑定，找回操作不会启用账号。
        SysUser target = sysUserService.lambdaQuery().select(SysUser::getId)
                .eq(SysUser::getId, parameter.getId()).last("FOR UPDATE").one();
        if (target == null) {
            throw new UserNotFoundException("目标用户不存在");
        }
        SysUserTwoFactor binding = userTwoFactorService.lambdaQuery()
                .select(SysUserTwoFactor::getId, SysUserTwoFactor::getUserId)
                .eq(SysUserTwoFactor::getUserId, target.getId())
                .eq(SysUserTwoFactor::getId, parameter.getBindingId()).one();
        // 绑定在弹窗打开后可能被替换，旧请求及重试均不能移除用户新绑定的验证器。
        if (binding == null) {
            throw new IllegalArgumentException("两步验证绑定已变更，请刷新用户列表");
        }
        removeTwoFactorBinding(binding);
        noticeService.addSystemMessages(Set.of(target.getId()), "两步验证已被管理员重置", "管理员已解除你的验证器绑定。请在个人信息页重新绑定验证器。");
    }

    /**
     * 撤销当前账号在其他终端的指定会话。
     *
     * @param sessionId 公开会话标识
     */
    @Override
    public void revokeLoginSession(String sessionId) {
        // 目标账号由登录上下文确定，底层仅在该账号的令牌中匹配标识。
        authenticationSession.kickoutSession(AuthUserType.SYSTEM, authenticationContext.getUserId(), sessionId);
    }

    /**
     * 使当前账号的所有终端一并退出。
     */
    @Override
    public void logoutAllSessions() {
        authenticationSession.kickout(AuthUserType.SYSTEM, Set.of(authenticationContext.getUserId()));
    }

    /**
     * 注销当前登录会话。
     */
    @Override
    public void logout() {
        authenticationSession.logout();
    }

    /**
     * 对外提供服务前初始化管理员凭据，撤销仍需改密或强制绑定验证器的旧会话。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void afterSingletonsInstantiated() {
        // 多实例启动时按主键顺序锁定账号，确保同一管理员只生成一次临时密码。
        List<SysUser> administrators = sysUserService.lambdaQuery()
                .select(SysUser::getId, SysUser::getInitialPassword, SysUser::getPassword)
                .eq(SysUser::getSuperAdministrator, true).orderByAsc(SysUser::getId).last("FOR UPDATE").list();
        Set<Long> revokedUserIds = new HashSet<>();
        for (SysUser user : administrators) {
            if (!Boolean.TRUE.equals(user.getInitialPassword())) {
                continue;
            }
            revokedUserIds.add(user.getId());
            // 只替换迁移时写入的占位符，重启时仍可使用之前生成的临时凭据。
            if ("!".equals(user.getPassword())) {
                String passwordHash = initialPasswordFile.createInitialPassword(user.getId());
                if (!sysUserService.lambdaUpdate().eq(SysUser::getId, user.getId())
                        .set(SysUser::getPassword, passwordHash).update()) {
                    throw new ServiceException("初始化管理员凭据失败");
                }
            }
        }
        if (securityProperties.isRequireAdminTwoFactor() && !administrators.isEmpty()) {
            // 升级为强制绑定时，只撤销未绑定管理员和待改密账号的旧会话。
            Set<Long> unboundUserIds = administrators.stream().map(SysUser::getId).collect(Collectors.toCollection(HashSet::new));
            userTwoFactorService.lambdaQuery().select(SysUserTwoFactor::getUserId)
                    .in(SysUserTwoFactor::getUserId, unboundUserIds).list()
                    .forEach(binding -> unboundUserIds.remove(binding.getUserId()));
            revokedUserIds.addAll(unboundUserIds);
        }
        if (!revokedUserIds.isEmpty()) {
            // 凭据写入提交后再撤销旧会话，回滚时保留原会话。
            authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, revokedUserIds);
        }
    }

    /**
     * 查询当前登录账号并确认账号仍可用。
     *
     * @return 当前有效账号
     */
    private SysUser getCurrentActiveUser() {
        SysUser user = sysUserService.getById(authenticationContext.getUserId());
        if (user == null) {
            throw new UserNotFoundException("当前登录用户不存在");
        }
        if (SysUserStatus.DISABLED.matches(user.getStatus())) {
            throw new UserDisableException("用户已被禁用");
        }
        return user;
    }

    /**
     * 串行处理同一账号的登录、绑定和找回，重新确认账号有效。
     *
     * @param userId 已通过第一步认证的账号主键
     * @return 加锁后的最新账号
     */
    private SysUser lockActiveUser(Long userId) {
        // 绑定前没有凭据行可锁；锁定一直存在的用户行，使首次启用也和密码登录互斥。
        SysUser user = sysUserService.lambdaQuery().eq(SysUser::getId, userId).last("FOR UPDATE").one();
        if (user == null || SysUserStatus.DISABLED.matches(user.getStatus())) {
            throw new IllegalArgumentException("账号已不可用，请重新登录");
        }
        return user;
    }

    /**
     * 锁定本人账号并核验当前密码，确保绑定变更与改密按顺序生效。
     *
     * @param userId 当前用户主键
     * @param password 本人提交的当前密码
     * @return 已验证并加锁的账号
     */
    private SysUser lockActiveUserWithPassword(Long userId, String password) {
        SysUser user = lockActiveUser(userId);
        if (!BCryptUtils.matches(password, user.getPassword())) {
            throw new IllegalArgumentException("当前密码不正确");
        }
        return user;
    }

    /**
     * 在已提交读事务中锁定有效账号，串行执行登录签发和后续凭证核验。
     *
     * @param userId 经密码或服务端登录凭证确认的账号编号
     * @param operation 需要在账号行锁内完成的认证步骤
     * @return 本次认证结果
     */
    private LoginResultVO executeLogin(Long userId, Function<SysUser, LoginResultVO> operation) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction.execute(status -> operation.apply(lockActiveUser(userId)));
    }

    /**
     * 按当前开关和题型一次性核验登录验证码，仅将有效挑战的错误作答记入失败策略。
     *
     * @param loginDTO 登录参数
     * @param clientAddress 本次登录的客户端地址
     * @param failurePolicy 当前来源的验证码错误策略，未启用时为空
     * @return 校验失败原因，验证通过时为空
     */
    private String getCaptchaError(AuthLoginDTO loginDTO, String clientAddress, SysSecurityPolicy failurePolicy) {
        // 登录时以服务端开关为准，不能通过省略前端步骤绕过验证。
        List<CaptchaType> types = configService.getLoginCaptchaTypes();
        if (types.isEmpty()) {
            return null;
        }
        if (loginDTO.getCaptcha() == null) {
            return "请先完成安全验证";
        }
        CaptchaService.Verification result = captchaService.verifyCaptcha(
                LOGIN_CAPTCHA_SCENE, clientAddress, types, loginDTO.getCaptcha());
        if (result == CaptchaService.Verification.EXPIRED) {
            return "验证码已失效，请重新验证";
        }
        // 只累计已签发且实际答错的验证码，答对后清除连续错误计数。
        if (result != CaptchaService.Verification.PASSED) {
            applyLoginPolicy(failurePolicy, clientAddress, null, true);
            return "验证未通过，请重新验证";
        }
        if (failurePolicy != null) {
            securityPolicyService.clearCaptchaFailures(failurePolicy, clientAddress);
        }
        return null;
    }

    /**
     * 签发与客户端地址及当前账号安全状态绑定的短时登录凭证。
     *
     * @param user 已通过密码验证的系统账号
     * @param bindingId 密码验证时的验证器绑定编号
     * @param clientAddress 发起请求的客户端地址
     * @param purpose 首次改密或强制绑定，普通两步验证沿用无用途标记的凭证
     * @return 客户端继续验证时使用的凭证及步骤
     */
    private LoginResultVO issueLoginChallenge(SysUser user, Long bindingId, String clientAddress, String purpose) {
        LoginResultVO pending = new LoginResultVO();
        String challengeId = IdUtils.uuid32();
        Map<String, String> challenge = new HashMap<>();
        challenge.put("userId", user.getId().toString());
        challenge.put("proof", getLoginChallengeProof(user.getPassword(), bindingId));
        if (CHANGE_PASSWORD.equals(purpose)) {
            challenge.put("purpose", CHANGE_PASSWORD);
            pending.setPasswordChangeRequired(true);
        } else if (ENROLL_AUTHENTICATOR.equals(purpose)) {
            // 绑定资料仅在密码通过后返回。Redis 登录挑战只保存申请编号，不复制密钥和恢复码。
            limitTwoFactorAttempts(user.getId());
            TwoFactorSetupVO setup = createEnrollment(user);
            pending.setSetup(setup);
            challenge.put("purpose", ENROLL_AUTHENTICATOR);
            challenge.put("setupId", setup.getSetupId());
        }
        int lifetime = securityProperties.getChallengeSeconds();
        RedisUtils.setCacheObject(TWO_FACTOR_LOGIN_PREFIX + challengeId + ":" + clientAddress, challenge, Duration.ofSeconds(lifetime));
        pending.setChallengeId(challengeId);
        pending.setChallengeExpiresIn(lifetime);
        return pending;
    }

    /**
     * 在账号行锁下校验服务端指定的登录步骤，凭据通过后只消费一次挑战。
     *
     * @param user 已锁定的当前账号
     * @param parameter 本次提交的密码或验证码
     * @param challengeKey 本次登录挑战的缓存键
     * @param challenge 签发时保存的凭证信息
     * @param address 本次登录来源地址
     * @return 改密、绑定、找回结果或正式登录会话
     */
    private LoginResultVO authenticateChallenge(SysUser user, TwoFactorLoginDTO parameter, String challengeKey,
                                                Map<String, String> challenge, String address) {
        Long userId = user.getId();
        SysUserTwoFactor binding = getTwoFactorBinding(userId);
        Long bindingId = binding == null ? null : binding.getId();
        // 改密或重新绑定后，第一步签发的凭证不能继续用于登录。
        if (!getLoginChallengeProof(user.getPassword(), bindingId).equals(challenge.get("proof"))) {
            throw new IllegalArgumentException("账号安全设置已变更，请返回密码登录");
        }
        String purpose = challenge.get("purpose");
        if (CHANGE_PASSWORD.equals(purpose)) {
            return changeInitialPassword(user, challengeKey, parameter.getNewPassword());
        }
        String code = parameter.getCode();
        if (code == null) {
            throw new IllegalArgumentException("请提交本次验证要求的动态码");
        }
        if (ENROLL_AUTHENTICATOR.equals(purpose)) {
            // 强制绑定只对仍未绑定且已完成首次改密的管理员有效。
            if (binding != null || !requiresEnrollment(user) || Boolean.TRUE.equals(user.getInitialPassword())) {
                throw new IllegalArgumentException("登录步骤已变更，请重新登录");
            }
            TotpCredential credential = totpVerification.verifyEnrollment(userId, user.getPassword(), challenge.get("setupId"), code);
            consumeLoginChallenge(challengeKey);
            saveEnrollment(userId, credential);
            LoginResultVO result = new LoginResultVO();
            result.setEnrolled(true);
            SpringUtils.runAfterCommit(() -> log.info("管理员完成强制绑定，用户ID={}", userId));
            return result;
        }
        if (binding == null || purpose != null) {
            throw new IllegalArgumentException("登录步骤已变更，请重新登录");
        }

        OptionalLong step = verifySecondFactor(binding, code);
        consumeLoginChallenge(challengeKey);
        if (step.isEmpty()) {
            // 恢复码只解除原绑定，找回后必须重新登录。
            removeTwoFactorBinding(binding);
            securityPolicyService.clearAccountRestrictionsAfterCommit(user.getUsername());
            noticeService.addSystemMessages(Set.of(userId), "已使用恢复码解除两步验证", "你的账号已使用恢复码解除原验证器绑定。请重新登录并绑定验证器。");
            LoginResultVO result = new LoginResultVO();
            result.setRecovered(true);
            SpringUtils.runAfterCommit(() -> log.info("已通过恢复码验证本人身份，用户ID={}", userId));
            return result;
        }
        // 在行锁释放前记录时间步，同一动态码不能再次换取会话或改密凭证。
        SysUserTwoFactor usage = new SysUserTwoFactor();
        usage.setId(bindingId);
        usage.setLastStep(step.getAsLong());
        if (!userTwoFactorService.updateById(usage)) {
            throw new ServiceException("保存动态码使用状态失败");
        }
        if (Boolean.TRUE.equals(user.getInitialPassword())) {
            return issueLoginChallenge(user, bindingId, address, CHANGE_PASSWORD);
        }
        return completeLogin(user, user.getUsername(), address, "两步验证登录成功");
    }

    /**
     * 在首次改密挑战中撤销临时凭据，不直接签发登录会话。
     *
     * @param user 已锁定并核对挑战版本的用户
     * @param challengeKey 首次改密挑战键
     * @param newPassword 用户设置的新密码
     * @return 要求重新登录的改密完成状态
     */
    private LoginResultVO changeInitialPassword(SysUser user, String challengeKey, String newPassword) {
        Long userId = user.getId();
        if (!Boolean.TRUE.equals(user.getInitialPassword()) || newPassword == null) {
            throw new IllegalArgumentException("请设置新的登录密码");
        }
        if (BCryptUtils.matches(newPassword, user.getPassword())) {
            throw new IllegalArgumentException("新密码不能与临时密码相同");
        }
        consumeLoginChallenge(challengeKey);
        if (!sysUserService.lambdaUpdate().eq(SysUser::getId, userId).eq(SysUser::getInitialPassword, true)
                .set(SysUser::getPassword, BCryptUtils.encode(newPassword))
                .set(SysUser::getInitialPassword, false).update()) {
            throw new ServiceException("首次设置密码失败");
        }
        // 改密回滚时，原临时密码和文件仍须有效。
        SpringUtils.runAfterCommit(() -> {
            initialPasswordFile.deleteInitialPassword(userId);
            log.info("管理员首次设置密码，用户ID={}", userId);
        });
        securityPolicyService.clearAccountRestrictionsAfterCommit(user.getUsername());
        authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(userId));
        noticeService.addSystemMessages(Set.of(userId), "登录密码已设置", "临时凭据已失效，请使用新密码登录。");
        LoginResultVO result = new LoginResultVO();
        result.setPasswordChanged(true);
        return result;
    }

    /**
     * 在用户行锁内一次性消费挑战，过期和并发重放均不允许继续。
     *
     * @param key 本次登录挑战的缓存键
     */
    private void consumeLoginChallenge(String key) {
        if (RedisUtils.takeCacheObject(key) == null) {
            throw new IllegalArgumentException(CHALLENGE_EXPIRED);
        }
    }

    /**
     * 将临时凭证绑定到密码和当前验证器，改密或重新绑定会使原凭证失效。
     *
     * @param passwordHash 账号当前的密码摘要
     * @param bindingId 验证器绑定编号
     * @return 登录安全状态摘要
     */
    private static String getLoginChallengeProof(String passwordHash, Long bindingId) {
        return DigestUtils.sha256Hex(passwordHash + ":" + bindingId);
    }

    /**
     * 判断当前部署是否要求该管理员在首次登录时完成验证器绑定。
     *
     * @param user 已锁定的账号
     * @return 是否强制绑定
     */
    private boolean requiresEnrollment(SysUser user) {
        return securityProperties.isRequireAdminTwoFactor() && Boolean.TRUE.equals(user.getSuperAdministrator());
    }

    /**
     * 全部认证步骤通过后签发正式会话，并在登录事务中保存本人提醒。
     *
     * @param user 已通过全部认证的账号
     * @param loginName 本次审计记录中的登录名
     * @param address 此次登录的客户端地址
     * @param remark 登录成功的审计说明
     * @return 正式登录结果
     */
    private LoginResultVO completeLogin(SysUser user, String loginName, String address, String remark) {
        UserInfo userInfo = sysUserService.getUserAuthorizationSnapshot(user);
        // 先写消息再签发令牌，签发失败时消息随登录事务回滚。
        String content = address == null ? "你的账号已成功登录。" : "你的账号已成功登录，登录 IP 为 " + address + "。";
        noticeService.addSystemMessages(Set.of(user.getId()), "账号登录成功", content);
        LoginResultVO result = BeanConvertUtils.convert(authenticationSession.login(userInfo), LoginResultVO.class);
        // 只有签发事务提交才算登录成功，待改密、待绑定和找回流程均不发布成功事件。
        SpringUtils.runAfterCommit(() -> loginLogPublisher.publishLoginLog(loginName, address, LogStatus.SUCCESS, remark));
        return result;
    }

    /**
     * 查询有效绑定编号，密码登录和绑定状态检查只读取标识。
     *
     * @param userId 用户主键
     * @return 当前绑定编号，未绑定时为空
     */
    private Long getTwoFactorBindingId(Long userId) {
        SysUserTwoFactor binding = userTwoFactorService.lambdaQuery().select(SysUserTwoFactor::getId)
                .eq(SysUserTwoFactor::getUserId, userId).one();
        return binding == null ? null : binding.getId();
    }

    /**
     * 查询指定用户的有效绑定，未开启时返回空。
     *
     * @param userId 用户主键
     * @return 当前绑定
     */
    private SysUserTwoFactor getTwoFactorBinding(Long userId) {
        return userTwoFactorService.lambdaQuery()
                .select(SysUserTwoFactor::getId, SysUserTwoFactor::getUserId, SysUserTwoFactor::getLastStep,
                        SysUserTwoFactor::getEncryptedSecret, SysUserTwoFactor::getRecoveryHash)
                .eq(SysUserTwoFactor::getUserId, userId).one();
    }

    /**
     * 为已核实身份的账号生成一次性验证器绑定资料。
     *
     * @param user 已锁定的当前账号
     * @return 密钥与恢复资料
     */
    private TwoFactorSetupVO createEnrollment(SysUser user) {
        return BeanConvertUtils.convert(totpVerification.startEnrollment(user.getId(), user.getPassword()), TwoFactorSetupVO.class);
    }

    /**
     * 持久化首次验证成功的绑定，失效旧的登录会话。
     *
     * @param userId 绑定账号
     * @param credential 已校验的验证器凭据
     */
    private void saveEnrollment(Long userId, TotpCredential credential) {
        SysUserTwoFactor binding = new SysUserTwoFactor();
        binding.setUserId(userId);
        binding.setEncryptedSecret(credential.getEncryptedSecret());
        binding.setRecoveryHash(credential.getRecoveryHash());
        binding.setLastStep(credential.getLastStep());
        if (!userTwoFactorService.save(binding)) {
            throw new ServiceException("保存两步验证绑定失败");
        }
        noticeService.addSystemMessages(Set.of(userId), "已开启两步验证", "你的账号已绑定验证器，今后登录时需要输入动态码。");
        totpVerification.clearEnrollment(userId);
        // 此前仅凭密码建立的全部会话在提交成功后重新认证。
        authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(userId));
    }

    /**
     * 校验当前绑定的第二因素，解绑时无需再写入即将删除的动态码使用记录。
     *
     * @param binding 当前有效绑定
     * @param code 六位动态码或一次性恢复码
     * @return 动态码通过时返回使用的时间步，恢复码通过时为空
     */
    private OptionalLong verifySecondFactor(SysUserTwoFactor binding, String code) {
        // 恢复码只依赖绑定摘要，验证器主密钥不可用时仍可找回。
        if (RecoveryCodes.verifyIfRecoveryCode(code, binding.getRecoveryHash())) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(totpVerification.verifyCode(
                binding.getUserId(), binding.getEncryptedSecret(), binding.getLastStep(), code));
    }

    /**
     * 移除账号旧绑定，提交后使全部已有会话失效。
     *
     * @param binding 已经校验第二因素的绑定
     */
    private void removeTwoFactorBinding(SysUserTwoFactor binding) {
        if (!userTwoFactorService.removeById(binding.getId())) {
            throw new ServiceException("解除两步验证绑定失败");
        }
        authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(binding.getUserId()));
    }

    /**
     * 登录、绑定和找回共用同一账号的验证频率配额。
     *
     * @param userId 已确认的账号编号
     */
    private void limitTwoFactorAttempts(Long userId) {
        SysSecurityPolicy policy = securityPolicyService.getEnabledSecurityPoliciesByRuleCodes(List.of("TWO_FACTOR_RATE"))
                .get("TWO_FACTOR_RATE");
        applyLoginPolicy(policy, IPUtils.getClientIpAddress(), userId.toString(), true);
    }

    /**
     * 统计凭据失败及来源尝试过的不同账号。
     *
     * @param policies 本次请求启用的策略
     * @param address 客户端地址
     * @param username 登录表单中的用户名
     */
    private void addCredentialFailure(Map<String, SysSecurityPolicy> policies, String address, String username) {
        // 来源策略可能立即封禁并中断请求，先记账号失败，确保失败记录不会遗漏。
        applyLoginPolicy(policies.get("ACCOUNT_FAILURE"), address, username, true);
        applyLoginPolicy(policies.get("MULTI_FAILURE"), address, username, true);
    }

    /**
     * 执行登录策略，先记录本次命中，再决定是否终止当前请求。
     *
     * @param policy 当前策略，未启用时为空
     * @param address 来源地址
     * @param username 登录名或两步验证的账号编号，验证码入口为空
     * @param countAttempt 是否将本次尝试计入统计窗口
     */
    private void applyLoginPolicy(SysSecurityPolicy policy, String address, String username, boolean countAttempt) {
        if (policy == null) {
            return;
        }
        LoginPolicyResultDTO result = securityPolicyService.evaluateLoginPolicy(policy, address, username, countAttempt);
        if (result.getPolicy() != null) {
            // 先由独立事务保存事件、封禁及通知，登录事务回滚也不能丢失命中记录。
            securityEventService.addSecurityEvent(result);
            if ("BLOCK".equals(policy.getActionType())) {
                securityBanService.checkIpAccess(address);
            }
        }
        if (result.isDenied()) {
            throw new TooManyRequestsException("请求过于频繁，请稍后重试");
        }
    }
}
