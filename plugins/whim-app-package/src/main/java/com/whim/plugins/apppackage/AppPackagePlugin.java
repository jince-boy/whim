package com.whim.plugins.apppackage;

import com.whim.plugin.sdk.WhimPluginApplication;
import org.mybatis.spring.annotation.MapperScan;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 软件包发布与客户端更新入口。
 */
@WhimPluginApplication
@MapperScan("com.whim.plugins.apppackage.mapper")
public class AppPackagePlugin {
}
