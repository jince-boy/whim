package com.whim.plugin.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.mybatisplus.model.dto.PageQueryDTO;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.plugin.model.vo.InstalledPluginDetailVO;
import com.whim.plugin.model.vo.InstalledPluginVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 本地插件安装和已安装版本查询。
 */
public interface IInstalledPluginService extends IService<InstalledPlugin> {

    /**
     * 按安装时间倒序查询已安装的插件版本。
     *
     * @param query 分页参数
     * @return 安装记录分页
     */
    PageDataVO<InstalledPluginVO> getInstalledPluginPage(PageQueryDTO query);

    /**
     * 查询指定安装记录及其能力申请。
     *
     * @param id 安装记录主键
     * @return 安装详情
     */
    InstalledPluginDetailVO getInstalledPluginById(Long id);

    /**
     * 校验并保存本地插件包，重复上传相同版本和内容时返回已有记录。
     *
     * @param file 插件 ZIP 文件
     * @return 安装记录主键
     */
    Long installPlugin(MultipartFile file);
}
