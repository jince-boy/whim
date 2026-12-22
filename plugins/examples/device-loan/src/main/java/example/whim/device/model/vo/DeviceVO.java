package example.whim.device.model.vo;

import lombok.Value;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 仅向调用者提供设备台账所需字段。
 */
@Value
public class DeviceVO {
    Long id;
    Long deptId;
    String assetCode;
    String name;
    boolean borrowed;
}
