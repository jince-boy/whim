package example.whim.device.service;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.ServiceException;
import com.whim.mybatisplus.annotation.DataPermission;
import com.whim.mybatisplus.annotation.DataPermissionTable;
import com.whim.mybatisplus.model.dto.PageQueryDTO;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.mybatisplus.permission.DataPermissionContext;
import example.whim.device.mapper.DeviceItemMapper;
import example.whim.device.model.dto.DeviceAddDTO;
import example.whim.device.model.entity.DeviceItem;
import example.whim.device.model.entity.DeviceLoan;
import example.whim.device.model.vo.DeviceVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 在插件独立库中维护设备台账和领用流水。
 */
@Service
@RequiredArgsConstructor
public class DeviceService extends ServiceImpl<DeviceItemMapper, DeviceItem> {
    private final AuthenticationContext authentication;
    private final DeviceLoanService loans;

    /**
     * 在本次操作的数据范围内分页查询设备。
     *
     * @param query 分页条件
     * @return 可见设备分页
     */
    @DataPermission(permission = "plugin:deviceLoan:page", tables = @DataPermissionTable(name = "device_item"))
    public PageDataVO<DeviceVO> getDevicePage(PageQueryDTO query) {
        return new PageDataVO<>(lambdaQuery().orderByAsc(DeviceItem::getId).page(query.getPage())
                .convert(item -> new DeviceVO(item.getId(), item.getDeptId(), item.getAssetCode(),
                        item.getName(), item.getBorrowed())));
    }

    /**
     * 查询全库可借设备总数，仅公开数量。
     *
     * @return 未领用的设备数量
     */
    @Transactional(readOnly = true)
    public long getAvailableCount() {
        return lambdaQuery().eq(DeviceItem::getBorrowed, false).count();
    }

    /**
     * 登记设备并校验当前用户能否向指定部门新增数据。
     *
     * @param parameter 设备登记字段
     * @return 设备主键
     */
    @DataPermission(permission = "plugin:deviceLoan:add", tables = @DataPermissionTable(name = "device_item"))
    public Long addDevice(DeviceAddDTO parameter) {
        DataPermissionContext.checkOwnership("device_item", authentication.getUserId(), parameter.getDeptId());
        DeviceItem item = new DeviceItem();
        item.setDeptId(parameter.getDeptId());
        item.setAssetCode(parameter.getAssetCode());
        item.setName(parameter.getName());
        item.setBorrowed(false);
        if (!save(item)) {
            throw new ServiceException("设备登记失败");
        }
        return item.getId();
    }

    /**
     * 原子占用设备并记录当前登录用户的领用流水。
     *
     * @param id 设备主键
     */
    @Transactional
    @DataPermission(permission = "plugin:deviceLoan:borrow", tables = {
            @DataPermissionTable(name = "device_item"), @DataPermissionTable(name = "device_loan")})
    public void borrowDevice(Long id) {
        DeviceItem item = getById(id);
        if (item == null) {
            throw new ServiceException("设备不存在或不可见");
        }
        Long userId = authentication.getUserId();
        DataPermissionContext.checkOwnership("device_loan", userId, item.getDeptId());
        // 仅第一位领用者能完成条件更新，流水写入失败时由同一事务释放设备。
        if (!lambdaUpdate().eq(DeviceItem::getId, id).eq(DeviceItem::getBorrowed, false)
                .set(DeviceItem::getBorrowed, true).update(new DeviceItem())) {
            throw new ServiceException("设备已被领用");
        }
        DeviceLoan loan = new DeviceLoan();
        loan.setDeviceId(id);
        loan.setDeptId(item.getDeptId());
        loan.setBorrowerId(userId);
        if (!loans.save(loan)) {
            throw new ServiceException("保存设备领用记录失败");
        }
    }
}
