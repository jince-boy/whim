package example.whim.organization.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 删除备忘所需的主键和原版本。
 */
@Data
public class NoteDeleteDTO {
    @NotNull(message = "请选择备忘")
    private Long id;

    @NotNull(message = "缺少备忘版本")
    private Integer version;
}
