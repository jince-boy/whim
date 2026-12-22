package example.whim.device.controller;

import com.whim.mybatisplus.model.dto.PageQueryDTO;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.plugin.sdk.model.vo.PluginDepartment;
import com.whim.plugin.sdk.service.OrganizationService;
import com.whim.satoken.annotation.SystemCheckPermission;
import com.whim.web.model.Result;
import example.whim.device.model.dto.DeviceAddDTO;
import example.whim.device.model.vo.DeviceVO;
import example.whim.device.service.DeviceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 设备领用插件的内部操作入口，不监听外部 HTTP 端口。
 */
@RestController
@RequestMapping("/device")
@RequiredArgsConstructor
public class DeviceController {
    private final DeviceService devices;
    private final OrganizationService organization;

    /**
     * 查询可见设备。
     *
     * @param query 分页条件
     * @return 设备分页
     */
    @GetMapping("/page")
    @SystemCheckPermission("plugin:deviceLoan:page")
    public Result<PageDataVO<DeviceVO>> getDevicePage(@Valid PageQueryDTO query) {
        return Result.success(devices.getDevicePage(query));
    }

    /**
     * 查询可借设备数量，不包含部门和用户详情。
     *
     * @return 可借总数
     */
    @GetMapping("/available")
    public Result<Long> getAvailableCount() {
        return Result.success(devices.getAvailableCount());
    }

    /**
     * 向系统查询当前用户可见的正常部门。
     *
     * @return 可选部门树
     */
    @GetMapping("/departments")
    @SystemCheckPermission("plugin:deviceLoan:departments")
    public Result<List<PluginDepartment>> getDepartments() {
        return Result.success(organization.getDepartments(null, 0));
    }

    /**
     * 新增一项设备。
     *
     * @param parameter 设备登记信息
     * @return 设备主键
     */
    @PostMapping("/add")
    @SystemCheckPermission("plugin:deviceLoan:add")
    public Result<Long> addDevice(@Valid @RequestBody DeviceAddDTO parameter) {
        return Result.success(devices.addDevice(parameter));
    }

    /**
     * 为当前用户领用一项设备。
     *
     * @param id 设备主键
     * @return 领用结果
     */
    @PostMapping("/borrow")
    @SystemCheckPermission("plugin:deviceLoan:borrow")
    public Result<Void> borrowDevice(@RequestParam("id") Long id) {
        devices.borrowDevice(id);
        return Result.success();
    }
}
