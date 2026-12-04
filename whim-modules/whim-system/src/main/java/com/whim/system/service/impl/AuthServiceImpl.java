package com.whim.system.service.impl;

import com.baomidou.lock.annotation.Lock4j;
import com.baomidou.mybatisplus.extension.toolkit.Db;
import com.wf.captcha.GifCaptcha;
import com.whim.authenticator.recovery.RecoveryCodes;
import com.whim.authenticator.totp.TotpCredential;
import com.whim.authenticator.totp.TotpEnrollment;
import com.whim.authenticator.totp.TotpVerificationService;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.auth.AuthenticationSession;
import com.whim.core.auth.constants.AuthUserType;
import com.whim.core.auth.model.OnlineSessionInfo;
import com.whim.core.auth.model.PostInfo;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.LockException;
import com.whim.core.exception.ServiceException;
import com.whim.core.exception.TooManyRequestsException;
import com.whim.core.exception.UserDisableException;
import com.whim.core.exception.UserNotFoundException;
import com.whim.core.exception.UserPasswordNotMatchException;
import com.whim.core.utils.BCryptUtils;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.core.utils.IPUtils;
import com.whim.core.utils.IdUtils;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.redisson.api.BatchOptions;
import org.redisson.api.RBatch;
import org.redisson.api.RFuture;
import org.redisson.api.RLock;
import org.redisson.api.RateType;
import org.redisson.client.codec.LongCodec;
import org.redisson.client.codec.StringCodec;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * @author Jince
 * @date 2026/07/03
 * @description 系统账号登录防护、验证器绑定与恢复、个人资料和会话管理。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AuthServiceImpl implements IAuthService {

    private static final Duration CAPTCHA_LIFETIME = Duration.ofMinutes(2);

    private static final String CAPTCHA_KEY_PREFIX = "auth:loginCaptcha:";
    private static final String TWO_FACTOR_LOGIN_PREFIX = "auth:twoFactorLogin:";
    private static final String TWO_FACTOR_ATTEMPTS_PREFIX = "auth:twoFactorAttempts:";

    /**
     * 系统用户服务对象
     */
    private final ISysUserService sysUserService;
    private final ISysConfigService configService;
    private final ISysNoticeService noticeService;

    /**
     * 当前请求认证上下文
     */
    private final AuthenticationContext authenticationContext;

    /**
     * 认证会话操作对象
     */
    private final AuthenticationSession authenticationSession;
    private final LoginLogPublisher loginLogPublisher;
    private final TotpVerificationService totpVerification;
    private final ISecurityPolicyService securityPolicyService;
    private final ISecurityEventService securityEventService;
    private final ISecurityBanService securityBanService;
    private final RedisConnectionFactory redisConnectionFactory;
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
        // 密码修改与管理员重置保持一致：事务成功后失效全部旧会话，回滚不影响登录。
        authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(userId));
    }

    /**
     * 查询验证码开关，启用时签发与客户端地址绑定的 GIF 验证码。
     *
     * @param clientAddress 客户端地址
     * @return 验证码开关状态，启用时包含 GIF 图片及其有效期
     */
    @Override
    public LoginCaptchaVO createCaptcha(String clientAddress) {
        SysSecurityPolicy ratePolicy = securityPolicyService.lambdaQuery()
                .eq(SysSecurityPolicy::getRuleCode, "CAPTCHA_RATE").eq(SysSecurityPolicy::getEnabled, true).one();
        if (ratePolicy != null) {
            evaluatePolicy(ratePolicy, clientAddress, null, true);
        }
        LoginCaptchaVO result = new LoginCaptchaVO();
        result.setEnabled(configService.isLoginCaptchaEnabled());
        // 关闭时只告知页面当前状态，避免签发无用的挑战和 Redis 记录。
        if (!result.isEnabled()) {
            return result;
        }
        GifCaptcha captcha = new GifCaptcha(160, 60, 4);
        String uuid = IdUtils.uuid();
        RedisUtils.setCacheObject(CAPTCHA_KEY_PREFIX + uuid + ":" + clientAddress, captcha.text(), CAPTCHA_LIFETIME);
        result.setUuid(uuid);
        result.setImage(captcha.toBase64());
        result.setExpiresIn(CAPTCHA_LIFETIME.toSeconds());
        return result;
    }

    /**
     * 登录。
     *
     * @param loginDTO 登录参数
     * @return 登录结果
     */
    @Override
    public LoginResultVO login(AuthLoginDTO loginDTO) {
        String clientAddress = IPUtils.getClientIpAddress();
        // 一次请求共用同一版策略，入口检查和失败记账不会因管理员中途改配置而使用不同阈值。
        Map<String, SysSecurityPolicy> policies = securityPolicyService
                .getEnabledSecurityPoliciesByRuleCodes(List.of("LOGIN_RATE", "MULTI_FAILURE", "ACCOUNT_FAILURE"));
        checkLoginRequest(policies, clientAddress, loginDTO.getUsername());
        String loginName = loginDTO.getUsername().toLowerCase(Locale.ROOT);
        if (RedisUtils.rateLimiter("auth:loginUser:" + loginName, RateType.OVERALL, 10, 60, 120) < 0) {
            throw new TooManyRequestsException("登录请求过于频繁，请稍后重试");
        }
        LogStatus status = LogStatus.FAILURE;
        String remark = "认证服务异常";
        Long credentialFailureUserId = null;
        try {
            String captchaError = getCaptchaError(loginDTO, clientAddress);
            if (captchaError != null) {
                remark = captchaError;
                throw new IllegalArgumentException(remark);
            }
            SysUser user = sysUserService.getByUsername(loginDTO.getUsername());
            // 使用数据库确认的账号归集不同写法的登录，避免同一账号被拆成多个限流主体。
            String username = user == null ? loginDTO.getUsername() : user.getUsername();
            try {
                checkLoginRestriction(policies.get("ACCOUNT_FAILURE"), clientAddress, username);
            } catch (TooManyRequestsException exception) {
                remark = null;
                throw exception;
            }
            if (user == null || !BCryptUtils.matches(loginDTO.getPassword(), user.getPassword())) {
                credentialFailureUserId = user == null ? null : user.getId();
                remark = "用户名不存在或密码错误";
                addCredentialFailure(policies, clientAddress, username);
                throw new UserPasswordNotMatchException(remark);
            }
            if (SysUserStatus.DISABLED.matches(user.getStatus())) {
                remark = "用户已被禁用";
                throw new UserDisableException(remark);
            }
            // 只在最终签发阶段持有账号行锁，验证码、密码计算和拒绝事件均不占用登录事务连接。
            LoginResultVO result = getLoginTransaction().execute(transaction -> issuePasswordLogin(user, clientAddress));
            if (result.getChallengeId() != null) {
                remark = null;
            } else {
                status = LogStatus.SUCCESS;
                remark = "登录成功";
            }
            return result;
        } finally {
            if (remark != null) {
                publishLoginResult(loginDTO.getUsername(), clientAddress, status, remark, credentialFailureUserId);
            }
        }
    }

    /**
     * 创建使用已提交读隔离级别的会话签发事务。
     *
     * @return 登录事务模板
     */
    private TransactionTemplate getLoginTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction;
    }

    /**
     * 核对锁定后的最新账号资料，再签发令牌或登录挑战。
     *
     * @param user 已通过密码核验的账号
     * @param clientAddress 本次登录的客户端地址
     * @return 登录结果
     */
    private LoginResultVO issuePasswordLogin(SysUser user, String clientAddress) {
        SysUser current = lockActiveUser(user.getId());
        if (!current.getPassword().equals(user.getPassword())) {
            throw new IllegalArgumentException("密码已变更，请重新登录");
        }
        Long bindingId = getTwoFactorBindingId(current.getId());
        if (bindingId != null) {
            LoginResultVO pending = new LoginResultVO();
            pending.setChallengeId(issueLoginChallenge(current, bindingId, clientAddress));
            return pending;
        }
        return completeLogin(current, clientAddress);
    }

    /**
     * 核验短时登录凭证及第二因素，恢复码仅用于解除丢失的验证器。
     *
     * @param parameter 密码挑战凭证和动态码或恢复码
     * @return 正式登录结果或恢复完成状态
     */
    @Override
    public LoginResultVO verifyLogin(TwoFactorLoginDTO parameter) {
        String address = IPUtils.getClientIpAddress();
        String challengeKey = TWO_FACTOR_LOGIN_PREFIX + parameter.getChallengeId() + ":" + address;
        Map<String, String> challenge = RedisUtils.getCacheObject(challengeKey);
        if (challenge == null) {
            throw new IllegalArgumentException("登录验证已过期，请返回密码登录");
        }
        Long userId = Long.valueOf(challenge.get("userId"));
        limitTwoFactorAttempts(userId);
        Map<String, SysSecurityPolicy> policies = securityPolicyService
                .getEnabledSecurityPoliciesByRuleCodes(List.of("MULTI_FAILURE", "ACCOUNT_FAILURE"));
        SysSecurityPolicy accountPolicy = policies.get("ACCOUNT_FAILURE");
        try {
            return getLoginTransaction().execute(status ->
                    authenticateChallenge(parameter, address, challengeKey, challenge, userId, accountPolicy));
        } catch (LoginCodeMismatchException exception) {
            // 只有动态码实际错误才影响策略，过期挑战、并发消费或账号变更均不计入。
            addCredentialFailure(policies, address, exception.username);
            throw exception;
        }
    }

    /**
     * 在账号行锁下核对并消费两步验证挑战。
     *
     * @param parameter 二次验证请求
     * @param address 已核实的客户端地址
     * @param challengeKey 待消费的挑战键
     * @param challenge 已签发的凭证快照
     * @param userId 挑战所属用户
     * @param accountPolicy 本次请求使用的账号限制策略
     * @return 正式会话或找回结果
     */
    private LoginResultVO authenticateChallenge(TwoFactorLoginDTO parameter, String address, String challengeKey,
                                                Map<String, String> challenge, Long userId, SysSecurityPolicy accountPolicy) {
        SysUser user = lockActiveUser(userId);
        LogStatus status = LogStatus.FAILURE;
        checkLoginRestriction(accountPolicy, address, user.getUsername());
        String remark = "两步验证失败";
        Long credentialFailureUserId = null;
        try {
            SysUserTwoFactor binding = getTwoFactorBinding(userId);
            // 改密或重新绑定后，第一步签发的凭证不能继续用于登录。
            if (binding == null || !getLoginChallengeProof(user.getPassword(), binding.getId()).equals(challenge.get("proof"))) {
                throw new IllegalArgumentException("账号安全设置已变更，请返回密码登录");
            }
            OptionalLong step;
            try {
                step = verifySecondFactor(binding, parameter.getCode());
            } catch (IllegalArgumentException exception) {
                credentialFailureUserId = userId;
                throw new LoginCodeMismatchException(user.getUsername(), exception);
            }
            // 在账号行锁下原子消费凭证，失败的动态码可以重试，过期或已消费的凭证不能换取会话。
            if (RedisUtils.takeCacheObject(challengeKey) == null) {
                throw new IllegalArgumentException("登录验证已过期，请返回密码登录");
            }
            if (step.isEmpty()) {
                removeTwoFactorBinding(binding);
                noticeService.addSystemMessages(Set.of(userId), "已使用恢复码解除两步验证", "你的账号已使用恢复码解除原验证器绑定。请在个人信息页重新绑定验证器。");
                LoginResultVO result = new LoginResultVO();
                result.setRecovered(true);
                // 成功找回不会签发令牌，不计入登录成功或失败；审计只记录账号标识。
                log.info("已通过恢复码验证本人身份，用户ID={}", userId);
                remark = null;
                return result;
            }
            SysUserTwoFactor usage = new SysUserTwoFactor();
            usage.setId(binding.getId());
            usage.setLastStep(step.getAsLong());
            if (!Db.updateById(usage)) {
                throw new ServiceException("保存动态码使用状态失败");
            }
            LoginResultVO result = completeLogin(user, address);
            status = LogStatus.SUCCESS;
            remark = "两步验证登录成功";
            return result;
        } finally {
            if (remark != null) {
                publishLoginResult(user.getUsername(), address, status, remark, credentialFailureUserId);
            }
        }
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
        TotpEnrollment enrollment = totpVerification.startEnrollment(userId, user.getPassword());
        TwoFactorSetupVO setup = new TwoFactorSetupVO();
        setup.setSetupId(enrollment.getSetupId());
        setup.setSecret(enrollment.getSecret());
        setup.setRecoveryCode(enrollment.getRecoveryCode());
        return setup;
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
        SysUserTwoFactor binding = new SysUserTwoFactor();
        binding.setUserId(userId);
        binding.setEncryptedSecret(credential.getEncryptedSecret());
        binding.setRecoveryHash(credential.getRecoveryHash());
        binding.setLastStep(credential.getLastStep());
        if (!Db.save(binding)) {
            throw new ServiceException("保存两步验证绑定失败");
        }
        noticeService.addSystemMessages(Set.of(userId), "已开启两步验证", "你的账号已绑定验证器，今后登录时需要输入动态码。");
        totpVerification.clearEnrollment(userId);
        // 此前仅凭密码建立的全部会话在提交成功后重新认证。
        authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(userId));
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
        SysUserTwoFactor binding = Db.lambdaQuery(SysUserTwoFactor.class).select(SysUserTwoFactor::getId, SysUserTwoFactor::getUserId)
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
     * 注销当前登录会话。
     */
    @Override
    public void logout() {
        authenticationSession.logout();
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
     * 查询指定用户的有效绑定，未开启时返回空。
     *
     * @param userId 用户主键
     * @return 当前绑定
     */
    private SysUserTwoFactor getTwoFactorBinding(Long userId) {
        return Db.lambdaQuery(SysUserTwoFactor.class).select(SysUserTwoFactor::getId, SysUserTwoFactor::getUserId, SysUserTwoFactor::getLastStep,
                        SysUserTwoFactor::getEncryptedSecret, SysUserTwoFactor::getRecoveryHash)
                .eq(SysUserTwoFactor::getUserId, userId).one();
    }

    /**
     * 查询有效绑定编号，密码登录和绑定状态检查只读取标识。
     *
     * @param userId 用户主键
     * @return 当前绑定编号，未绑定时为空
     */
    private Long getTwoFactorBindingId(Long userId) {
        SysUserTwoFactor binding = Db.lambdaQuery(SysUserTwoFactor.class).select(SysUserTwoFactor::getId)
                .eq(SysUserTwoFactor::getUserId, userId).one();
        return binding == null ? null : binding.getId();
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
        if (!Db.removeById(binding.getId(), SysUserTwoFactor.class)) {
            throw new ServiceException("解除两步验证绑定失败");
        }
        authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(binding.getUserId()));
    }

    /**
     * 签发与客户端地址及当前账号安全状态绑定的短时登录凭证。
     *
     * @param user 已通过密码验证的系统账号
     * @param bindingId 密码验证时的验证器绑定编号
     * @param clientAddress 发起请求的客户端地址
     * @return 客户端继续验证时使用的凭证编号
     */
    private String issueLoginChallenge(SysUser user, Long bindingId, String clientAddress) {
        String challengeId = IdUtils.uuid32();
        Map<String, String> challenge = new HashMap<>();
        challenge.put("userId", user.getId().toString());
        challenge.put("proof", getLoginChallengeProof(user.getPassword(), bindingId));
        RedisUtils.setCacheObject(TWO_FACTOR_LOGIN_PREFIX + challengeId + ":" + clientAddress, challenge, Duration.ofMinutes(3));
        return challengeId;
    }

    /**
     * 限制同一账号在登录验证、绑定和找回过程中的尝试总数。
     *
     * @param userId 尝试验证的账号
     */
    private void limitTwoFactorAttempts(Long userId) {
        if (RedisUtils.rateLimiter(TWO_FACTOR_ATTEMPTS_PREFIX + userId, RateType.OVERALL, 8, 60, 120) < 0) {
            throw new TooManyRequestsException("验证过于频繁，请稍后再试");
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
     * @author Jince
     * @date 2026/12/02
     * @description 携带已核实账号的动态码错误，供登录事务结束后记录失败。
     */
    private static final class LoginCodeMismatchException extends IllegalArgumentException {
        private final String username;

        /**
         * 保留原动态码错误的客户端提示。
         *
         * @param username 挑战所属账号
         * @param cause 动态码校验异常
         */
        private LoginCodeMismatchException(String username, IllegalArgumentException cause) {
            super(cause.getMessage(), cause);
            this.username = username;
        }
    }

    /**
     * 全部认证步骤通过后签发正式会话，并在登录事务中保存本人提醒。
     *
     * @param user 已通过全部认证的账号
     * @param address 此次登录的客户端地址
     * @return 正式登录结果
     */
    private LoginResultVO completeLogin(SysUser user, String address) {
        UserInfo userInfo = sysUserService.getUserAuthorizationSnapshot(user);
        // 先写消息再签发令牌，签发失败时消息随登录事务回滚。
        String content = address == null ? "你的账号已成功登录。" : "你的账号已成功登录，登录 IP 为 " + address + "。";
        noticeService.addSystemMessages(Set.of(user.getId()), "账号登录成功", content);
        return BeanConvertUtils.convert(authenticationSession.login(userInfo), LoginResultVO.class);
    }

    /**
     * 在认证结果最终确定后记录日志，失败尝试独立于业务事务记录。
     *
     * @param username 登录用户名
     * @param address 客户端地址
     * @param status 认证结果
     * @param remark 认证结果说明
     * @param credentialFailureUserId 凭据校验失败的已知账号，其他结果为空
     */
    private void publishLoginResult(String username, String address, LogStatus status, String remark, Long credentialFailureUserId) {
        if (status == LogStatus.FAILURE || !TransactionSynchronizationManager.isSynchronizationActive()) {
            loginLogPublisher.publishLoginLog(username, address, status, remark, credentialFailureUserId);
            return;
        }
        // 只有动态码使用记录和登录事务确实提交后，才发布成功事件。
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 提交成功后发布登录成功事件。
             */
            @Override
            public void afterCommit() {
                loginLogPublisher.publishLoginLog(username, address, status, remark);
            }
        });
    }

    /**
     * 根据 UUID 和客户端地址一次性核验验证码并返回失败原因。
     *
     * @param loginDTO 登录参数
     * @param clientAddress 本次登录的客户端地址
     * @return 校验失败原因，验证通过时为空
     */
    private String getCaptchaError(AuthLoginDTO loginDTO, String clientAddress) {
        // 提交时重新读取服务端开关，页面打开后重新启用验证码也必须校验。
        if (!configService.isLoginCaptchaEnabled()) {
            return null;
        }
        if (loginDTO.getUuid() == null || loginDTO.getCaptchaCode() == null) {
            return "请输入登录验证码";
        }
        String captchaKey = CAPTCHA_KEY_PREFIX + loginDTO.getUuid() + ":" + clientAddress;
        String expected = RedisUtils.takeCacheObject(captchaKey);
        if (expected == null) {
            return "验证码已过期，请刷新后重试";
        }
        return expected.equalsIgnoreCase(loginDTO.getCaptchaCode()) ? null : "验证码不正确，请重新输入";
    }

    /**
     * 验证密码前检查登录频率和该来源已触发的多账号限制。
     *
     * @param policies 本次请求启用的策略，按策略编号降序排列
     * @param address 客户端地址
     * @param username 提交的登录账号
     */
    private void checkLoginRequest(Map<String, SysSecurityPolicy> policies, String address, String username) {
        // 同时启用多条入口策略时沿用策略编号降序，先命中的拒绝动作决定本次响应。
        for (SysSecurityPolicy policy : policies.values()) {
            if ("LOGIN_RATE".equals(policy.getRuleCode())) {
                evaluatePolicy(policy, address, username, true);
            } else if ("MULTI_FAILURE".equals(policy.getRuleCode())) {
                // 多账号失败只在凭据错误后累计，登录入口只检查已经生效的处置。
                checkLoginRestriction(policy, address, username);
            }
        }
    }

    /**
     * 检查来源或账号已生效的冷却和限流处置。
     *
     * @param policy 本次限制策略，未启用时为空
     * @param address 客户端地址
     * @param username 规范账号名，未知账号使用提交值
     */
    private void checkLoginRestriction(SysSecurityPolicy policy, String address, String username) {
        if (policy != null && ("LIMIT".equals(policy.getActionType()) || "COOLDOWN".equals(policy.getActionType()))) {
            evaluatePolicy(policy, address, username, false);
        }
    }

    /**
     * 统计凭据失败及来源尝试过的不同账号。
     *
     * @param policies 本次请求启用的策略
     * @param address 客户端地址
     * @param username 登录表单中的用户名
     */
    private void addCredentialFailure(Map<String, SysSecurityPolicy> policies, String address, String username) {
        // 来源策略可能立即封禁并中断请求，先记账号失败，确保两条策略都能处理本次错误。
        for (String code : List.of("ACCOUNT_FAILURE", "MULTI_FAILURE")) {
            SysSecurityPolicy policy = policies.get(code);
            if (policy != null) {
                evaluatePolicy(policy, address, username, true);
            }
        }
    }

    /**
     * 统计本次尝试或检查当前处置，并在命中策略时记录事件。
     *
     * @param policy 已启用的策略
     * @param address 来源 IP
     * @param username 登录账号，验证码入口为空
     * @param countAttempt 是否将本次尝试计入统计窗口
     */
    private void evaluatePolicy(SysSecurityPolicy policy, String address, String username, boolean countAttempt) {
        String ruleCode = policy.getRuleCode();
        String subject = "ACCOUNT_FAILURE".equals(ruleCode) ? normalizeLoginName(username) : address;
        // 只有按来源统计不同失败账号时，才需要为去重集合计算账号摘要。
        String accountHash = countAttempt && "MULTI_FAILURE".equals(ruleCode)
                ? DigestUtils.sha256Hex(normalizeLoginName(username)) : null;
        String prefix = "security:{" + policy.getId() + ":" + policy.getRevision() + ":" + DigestUtils.sha256Hex(subject) + "}:";
        boolean requestRule = ruleCode.endsWith("_RATE");
        String action = policy.getActionType();
        if (!countAttempt) {
            long activeUntil = RedisUtils.getAtomicValue(prefix + "active");
            if (activeUntil == 0L) {
                return;
            }
            // 冷却检查只读主节点，不会扣减配额；旧标记 1 的有效期由 Redis 控制。
            if ("COOLDOWN".equals(action)) {
                if (activeUntil == 1L || activeUntil > RedisUtils.getServerTimeMillis(redisConnectionFactory, prefix)) {
                    throw new TooManyRequestsException("请求过于频繁，请稍后重试");
                }
                return;
            }
        }
        boolean hit = false;
        boolean denied = false;
        long expiresAt = 0L;
        long windowMillis = Duration.ofMinutes(policy.getWindowMinutes()).toMillis();
        long nextWindow;
        long windowEndsAt;

        // 不同账号或来源独立计数。同一主体的多个实例共同决定本次是否建立处置。
        RLock lock = RedisUtils.getClient().getLock(prefix + "lock");
        try {
            if (!lock.tryLock(5, TimeUnit.SECONDS)) {
                throw new TooManyRequestsException("登录请求过于频繁，请稍后重试");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LockException("等待登录防护检查时被中断", exception);
        }
        try {
            long now = RedisUtils.getServerTimeMillis(redisConnectionFactory, prefix);
            long windowNumber = now / windowMillis;
            nextWindow = windowNumber + 1;
            windowEndsAt = nextWindow * windowMillis;
            RBatch changes = RedisUtils.getClient().createBatch(BatchOptions.defaults()
                    .executionMode(BatchOptions.ExecutionMode.IN_MEMORY_ATOMIC));
            if (countAttempt) {
                long count = addWindowAttempt(changes, prefix, windowNumber, windowEndsAt, accountHash, policy.getTriggerCount());
                // 请求频率允许用满配额，凭据错误达到阈值即触发策略。
                hit = requestRule ? count > policy.getTriggerCount() : count >= policy.getTriggerCount();
            }
            if ("LIMIT".equals(action) || "COOLDOWN".equals(action)) {
                expiresAt = getRestrictionExpiry(changes, prefix, now, hit, policy.getDurationMinutes());
            } else if (hit && "REJECT".equals(action)) {
                expiresAt = windowEndsAt;
                denied = true;
            }
            RFuture<Long> quotaUsed = null;
            if (expiresAt > now && (requestRule || !countAttempt)) {
                if ("LIMIT".equals(action)) {
                    Duration lifetime = Duration.ofMillis(Math.min(60_000L, expiresAt - now));
                    quotaUsed = RedisUtils.incrAtomicValueAsync(changes, prefix + "quota", lifetime);
                } else if ("COOLDOWN".equals(action)) {
                    denied = true;
                }
            }
            // 窗口计数、首次处置及本次配额一起提交，避免只记了失败次数却漏掉冷却或扣减。
            changes.execute();
            if (quotaUsed != null) {
                denied = quotaUsed.resultNow() > policy.getRatePerMinute();
            }
        } finally {
            lock.unlock();
        }

        if (hit) {
            // 数据库以同策略、主体和窗口聚合事件，封禁与通知由首次命中的事务创建。
            String restrictionKey = expiresAt == 0 ? null : prefix + ("REJECT".equals(action) ? "count" : "active");
            securityEventService.addSecurityEvent(policy, DigestUtils.sha256Hex(prefix + nextWindow), address, username,
                    restrictionKey, expiresAt, windowEndsAt);
            if ("BLOCK".equals(action)) {
                securityBanService.checkIpAccess(address);
            }
        }
        if (denied) {
            throw new TooManyRequestsException("请求过于频繁，请稍后重试");
        }
    }

    /**
     * 统一账号策略和跨账号去重使用的登录名。
     *
     * @param username 已提交或经数据库确认的登录名
     * @return 用于防护统计的规范登录名
     */
    private static String normalizeLoginName(String username) {
        return Normalizer.normalize(username.strip(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    /**
     * 将当前窗口的计数或账号去重写入同一批次，并返回本次操作后的计数。
     *
     * @param changes 持有主体锁时提交的写入批次
     * @param prefix 策略和主体共用的键前缀
     * @param windowNumber 当前统计窗口编号
     * @param endsAt 窗口的结束时间戳
     * @param accountHash 需要按账号去重时传入规范账号名摘要，普通计数为空
     * @param threshold 触发阈值，也是去重集合的容量上限
     * @return 本次尝试后的次数或不同账号数
     */
    private long addWindowAttempt(RBatch changes, String prefix, long windowNumber, long endsAt,
                                  String accountHash, int threshold) {
        String windowKey = prefix + "window";
        String countKey = prefix + "count";
        boolean newWindow = RedisUtils.getAtomicValue(windowKey) != windowNumber;
        Instant deadline = Instant.ofEpochMilli(endsAt);
        if (newWindow) {
            changes.getBucket(countKey).deleteAsync();
            changes.getBucket(windowKey, LongCodec.INSTANCE).setAsync(windowNumber);
            changes.getBucket(windowKey).expireAsync(deadline);
        }
        long count;
        if (accountHash != null) {
            count = 0;
            boolean addAccount = true;
            if (!newWindow) {
                // 从主节点一起读取集合大小和成员关系，避免副本延迟导致重复账号计数。
                RBatch snapshot = RedisUtils.getClient().createBatch(BatchOptions.defaults()
                        .executionMode(BatchOptions.ExecutionMode.REDIS_WRITE_ATOMIC));
                RFuture<Integer> size = snapshot.getSet(countKey, StringCodec.INSTANCE).sizeAsync();
                RFuture<Boolean> present = snapshot.getSet(countKey, StringCodec.INSTANCE).containsAsync(accountHash);
                snapshot.execute();
                count = size.resultNow();
                addAccount = count < threshold && !present.resultNow();
            }
            if (addAccount) {
                changes.getSet(countKey, StringCodec.INSTANCE).addAsync(accountHash);
                count++;
            }
        } else {
            count = newWindow ? 1 : RedisUtils.getAtomicValue(countKey) + 1;
            changes.getAtomicLong(countKey).incrementAndGetAsync();
        }
        changes.getBucket(countKey).expireAsync(deadline);
        return count;
    }

    /**
     * 获取现行处置的到期时间，首次命中时在同一批次建立处置并重置配额。
     *
     * @param changes 当前主体的写入批次
     * @param prefix 策略和主体共用的键前缀
     * @param now Redis 当前时间戳
     * @param hit 本次尝试是否命中阈值
     * @param minutes 配置的处置时长
     * @return 处置到期时间戳，没有生效处置时为零
     */
    private long getRestrictionExpiry(RBatch changes, String prefix, long now, boolean hit, int minutes) {
        String activeKey = prefix + "active";
        long activeUntil = RedisUtils.getAtomicValue(activeKey);
        if (activeUntil == 1L) {
            // 旧标记只存 1，从相同主节点取剩余期限，避免读到尚未同步的副本。
            RBatch snapshot = RedisUtils.getClient().createBatch(BatchOptions.defaults()
                    .executionMode(BatchOptions.ExecutionMode.REDIS_WRITE_ATOMIC));
            RFuture<Long> remaining = snapshot.getBucket(activeKey).remainTimeToLiveAsync();
            snapshot.execute();
            activeUntil = now + Math.max(0L, remaining.resultNow());
        }
        if (activeUntil > now) {
            return activeUntil;
        }
        if (!hit) {
            return 0L;
        }
        long expiresAt = now + Duration.ofMinutes(minutes).toMillis();
        changes.getBucket(activeKey, LongCodec.INSTANCE).setAsync(expiresAt);
        changes.getBucket(activeKey).expireAsync(Instant.ofEpochMilli(expiresAt));
        changes.getBucket(prefix + "quota").deleteAsync();
        return expiresAt;
    }
}
