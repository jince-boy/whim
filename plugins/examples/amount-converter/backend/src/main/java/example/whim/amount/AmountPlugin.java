package example.whim.amount;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 金额转换插件的独立 Spring 配置。
 */
@Configuration(proxyBeanMethods = false)
@ComponentScan
public class AmountPlugin {
}
