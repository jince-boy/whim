package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.system.mapper.SysUserTwoFactorMapper;
import com.whim.system.model.entity.SysUserTwoFactor;
import com.whim.system.service.ISysUserTwoFactorService;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/12/29
 * @description 用户两步验证绑定基础服务实现。
 */
@Service
public class SysUserTwoFactorServiceImpl extends ServiceImpl<SysUserTwoFactorMapper, SysUserTwoFactor>
        implements ISysUserTwoFactorService {
}
