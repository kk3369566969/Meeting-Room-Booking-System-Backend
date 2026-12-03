package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 带原因的简单指令入参（取消预约、解除停用、解除处罚等共用）。
 */
@Data
public class ReasonDTO {

    private String reason;
}
