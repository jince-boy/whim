package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.system.mapper.SysFileUploadTaskMapper;
import com.whim.system.model.entity.SysFileUploadTask;
import com.whim.system.service.ISysFileUploadTaskService;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/12/29
 * @description 文件上传任务基础服务实现。
 */
@Service
public class SysFileUploadTaskServiceImpl extends ServiceImpl<SysFileUploadTaskMapper, SysFileUploadTask>
        implements ISysFileUploadTaskService {
}
