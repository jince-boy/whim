package example.whim.plugin.service;

import com.whim.core.utils.AmountUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 复用 Whim 框架的金额计算。
 */
@Service
public class AmountService {

    /**
     * 将整数金额转换为元。
     *
     * @param cents 金额分值
     * @return 换算后的金额
     */
    public BigDecimal convertAmount(long cents) {
        return AmountUtils.fromCent(cents);
    }
}
