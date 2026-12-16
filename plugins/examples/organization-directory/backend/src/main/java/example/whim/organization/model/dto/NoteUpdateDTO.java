package example.whim.organization.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 编辑个人备忘时提交的版本及内容。
 */
@Data
public class NoteUpdateDTO {
    @NotNull(message = "请选择备忘")
    private Long id;

    @NotNull(message = "缺少备忘版本")
    private Integer version;

    @NotBlank(message = "请输入备忘标题")
    @Size(max = 128, message = "标题最多 128 个字符")
    private String title;

    @NotBlank(message = "请输入备忘内容")
    @Size(max = 2000, message = "内容最多 2000 个字符")
    private String value;
}
