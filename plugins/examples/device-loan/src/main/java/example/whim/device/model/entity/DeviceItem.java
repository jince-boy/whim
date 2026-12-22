package example.whim.device.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 设备台账。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DeviceItem extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long deptId;
    private String assetCode;
    private String name;
    private Boolean borrowed;
    @TableLogic
    private Long deleted;
}
