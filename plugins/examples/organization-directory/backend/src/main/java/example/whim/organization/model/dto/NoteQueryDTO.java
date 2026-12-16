package example.whim.organization.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 个人备忘的查询条件。
 */
@Data
public class NoteQueryDTO {
    @Size(max = 128, message = "标题最多 128 个字符")
    private String title;

    @Min(value = 1, message = "页码须从 1 开始")
    private int pageNum;

    @Min(value = 1, message = "每页至少 1 条")
    @Max(value = 100, message = "每页最多 100 条")
    private int pageSize;
}
