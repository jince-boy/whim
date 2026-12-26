package com.whim.plugin.service;

import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.dto.PluginRouteDTO;
import com.whim.plugin.model.dto.PluginUninstallDTO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 管理插件启停、卸载、工作区和业务调用。
 */
public interface IPluginRuntimeService {

    /**
     * 返回当前用户有权打开的页面以及允许操作与授权的能力。
     *
     * @param pluginId 插件标识
     * @return 页面资源及当前账号允许调用的业务接口
     */
    Map<String, Object> getPluginPage(String pluginId);

    /**
     * 仅从宿主已发布的版本中读取工作区资源。
     *
     * @param digest 安装包摘要
     * @param path 以斜杠开头的资源路径
     * @return 资源内容，未发布或路径无效时为空
     */
    byte[] getPluginAsset(String digest, String path);

    /**
     * 执行经管理员和宿主共同批准的公开查询。
     *
     * @param query 插件标识、操作码和查询条件
     * @return 本次可公开的字段
     */
    JsonNode getPublicResult(Map<String, String> query);

    /**
     * 在同一事务中保存权限或切换插件状态，运行授权和风险确认一同提交。
     *
     * @param change 安装记录、目标状态和所选能力
     */
    void configurePlugin(PluginActivationDTO change);

    /**
     * 卸载一个版本并按管理员选择保留数据或清理该版本管理的业务表和附件。
     *
     * @param parameter 卸载目标与数据保留选择
     * @return 是否已完成卸载及所选清理操作
     */
    boolean uninstallPlugin(PluginUninstallDTO parameter);

    /**
     * 只在已启用版本中解析方法和路径，复用工作区的授权、版本与附件限制。
     *
     * @param route 当前版本及业务路由请求
     * @return 插件业务结果
     */
    JsonNode invokePluginRoute(PluginRouteDTO route);

    /**
     * 向当前版本的授权操作提交业务附件。
     *
     * @param command 插件标识、操作码和业务参数
     * @param file 本次上传的附件
     * @return 业务处理结果
     */
    JsonNode uploadPluginFile(PluginOperationDTO command, MultipartFile file);

    /**
     * 验证公开下载授权和附件归属，释放安装行锁后输出文件。
     *
     * @param query 插件标识、操作码和查询条件
     * @param response 附件下载响应
     * @return 已输出附件时返回 true，无可用附件时返回 false
     */
    boolean downloadPublicAttachment(Map<String, String> query, HttpServletResponse response);
}
