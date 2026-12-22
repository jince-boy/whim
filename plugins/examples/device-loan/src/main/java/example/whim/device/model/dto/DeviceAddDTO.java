package example.whim.device.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 创建部门设备的业务字段。
 */
@Data
public class DeviceAddDTO {
    @NotNull(message = "请选择所属部门")
    private Long deptId;
    @NotBlank(message = "请输入资产编号")
    @Size(max = 64, message = "资产编号最多 64 个字符")
    private String assetCode;
    @NotBlank(message = "请输入设备名称")
    @Size(max = 100, message = "设备名称最多 100 个字符")
    private String name;
}
