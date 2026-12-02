package com.whim.system.model.dto.security;

import com.whim.mybatisplus.model.dto.PageQueryDTO;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 封禁记录查询条件。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SecurityBanQueryDTO extends PageQueryDTO {
    private Long eventId;
    private String address;
    @Pattern(regexp = "ACTIVE|EXPIRED|RELEASED", message = "封禁状态无效")
    private String status;
}
