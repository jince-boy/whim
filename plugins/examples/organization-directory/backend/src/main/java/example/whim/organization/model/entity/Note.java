package example.whim.organization.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 个人备忘。
 */
@Data
@TableName("plugin_organization_directory_note")
public class Note {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String content;
    private Integer version;
    @TableLogic(value = "0", delval = "id")
    private Long deleted;
}
