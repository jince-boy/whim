package example.whim.plugin.controller;

import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.web.model.Result;
import example.whim.plugin.service.AmountService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 金额换算接口。
 */
@RestController
@RequestMapping("/amount")
@RequiredArgsConstructor
public class AmountController {
    private final AmountService amounts;

    /**
     * 将分转换成元。
     *
     * @param cents 金额分值
     * @return 以元为单位的金额
     */
    @GetMapping("/convert")
    @SystemCheckPermission("plugin:__PLUGIN_ID__:convert")
    public Result<BigDecimal> convertAmount(@RequestParam("cents") Long cents) {
        return Result.success(amounts.convertAmount(cents));
    }
}
