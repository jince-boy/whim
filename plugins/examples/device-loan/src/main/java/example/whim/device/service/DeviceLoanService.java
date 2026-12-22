package example.whim.device.service;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import example.whim.device.mapper.DeviceLoanMapper;
import example.whim.device.model.entity.DeviceLoan;
import org.springframework.stereotype.Service;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 设备领用流水持久化，参与设备服务开启的事务。
 */
@Service
public class DeviceLoanService extends ServiceImpl<DeviceLoanMapper, DeviceLoan> {
}
