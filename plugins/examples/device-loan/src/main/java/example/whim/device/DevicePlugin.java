package example.whim.device;

import com.whim.plugin.sdk.WhimPluginApplication;
import org.mybatis.spring.annotation.MapperScan;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 设备领用插件的 Spring 入口。
 */
@WhimPluginApplication
@MapperScan("example.whim.device.mapper")
public class DevicePlugin {
}
