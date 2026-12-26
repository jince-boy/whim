package com.whim.system.model.vo.auth;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.whim.core.auth.model.AuthenticationToken;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Getter;
import lombok.Setter;

/**
 * @author Jince
 * @date 2026/11/22
 * @description 登录令牌、待验证挑战或恢复完成状态。
 */
@Getter
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
@AutoMapper(target = AuthenticationToken.class, convertGenerate = false)
public class LoginResultVO extends AuthenticationToken {
    /** 仅在尚需改密、绑定或验证时返回，不能访问业务接口。 */
    private String challengeId;
    /** 本次挑战剩余秒数。 */
    private Integer challengeExpiresIn;
    /** 首次使用临时凭据时要求改密。 */
    private Boolean passwordChangeRequired;
    /** 强制绑定时仅向本次密码验证通过的客户端提供。 */
    private TwoFactorSetupVO setup;
    /** 首次设置密码完成，需重新登录。 */
    private Boolean passwordChanged;
    /** 完成强制绑定后需用新的动态码登录。 */
    private Boolean enrolled;
    /** 仅在恢复码解除旧绑定后返回，客户端需重新登录。 */
    private Boolean recovered;
}
