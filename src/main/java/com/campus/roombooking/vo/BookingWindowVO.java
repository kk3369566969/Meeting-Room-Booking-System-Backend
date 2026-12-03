package com.campus.roombooking.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 可预约窗口：今天 ~ 今天+maxAdvanceDays。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BookingWindowVO {

    private String first;
    private String last;
    private int days;
    private int maxAdvanceDays;
    private Manager manager;

    /** 负责人公开联系方式（超窗预约需线下申请）。 */
    public record Manager(String name, String qq) {
    }
}
