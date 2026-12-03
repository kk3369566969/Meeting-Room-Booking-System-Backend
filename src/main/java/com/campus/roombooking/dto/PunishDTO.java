package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 对用户施加使用限制入参：days 为 7—180 的整数。
 */
@Data
public class PunishDTO {

    private Integer days;
    private String reason;
}
