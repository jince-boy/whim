package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.system.mapper.SysFileStorageMapper;
import com.whim.system.model.entity.SysFileStorage;
import com.whim.system.service.ISysFileStorageService;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/12/29
 * @description 文件存储配置基础服务实现。
 */
@Service
public class SysFileStorageServiceImpl extends ServiceImpl<SysFileStorageMapper, SysFileStorage>
        implements ISysFileStorageService {
}
