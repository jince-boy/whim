package example.whim.device.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 设备领用记录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DeviceLoan extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long deptId;
    private Long deviceId;
    private Long borrowerId;
    @TableLogic
    private Long deleted;
}
