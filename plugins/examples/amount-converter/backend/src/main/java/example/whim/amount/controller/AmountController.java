package example.whim.amount.controller;

import com.whim.core.utils.AmountUtils;
import com.whim.web.model.Result;
import example.whim.amount.model.dto.AmountDTO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 通过内置框架将人民币金额转换为大写金额或整数分。
 */
@RestController
@RequestMapping("/amount")
public class AmountController {

    /**
     * 获取中文大写金额。
     *
     * @param parameter 待转换的人民币金额
     * @return 大写金额
     */
    @PostMapping("/uppercase")
    public Result<String> getUppercaseAmount(@Valid @RequestBody AmountDTO parameter) {
        return Result.success("金额转换成功", AmountUtils.toChineseUppercase(parameter.getAmount()));
    }

    /**
     * 获取精确到分的整数金额。
     *
     * @param parameter 待转换的人民币金额
     * @return 金额分值
     */
    @PostMapping("/cent")
    public Result<Long> getAmountInCent(@Valid @RequestBody AmountDTO parameter) {
        return Result.success(AmountUtils.toCent(parameter.getAmount()));
    }
}
