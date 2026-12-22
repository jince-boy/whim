package example.whim.amount.model.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 人民币金额，限定在元、万、亿三个万进制分组内。
 */
@Data
public class AmountDTO {
    @NotNull(message = "请输入金额")
    @Digits(integer = 12, fraction = 2, message = "金额最多包含十二位整数和两位小数")
    private BigDecimal amount;
}
