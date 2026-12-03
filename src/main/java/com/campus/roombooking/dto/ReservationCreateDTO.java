package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 新建预约入参。
 * requestId 由客户端生成（8—100 字），同一用户下唯一，用于幂等重试。
 */
@Data
public class ReservationCreateDTO {

    private String roomId;
    private String date;
    private String start;
    private String end;
    private String responsibleTeacher;
    private String borrowerName;
    private String purpose;
    private Integer attendees;
    private String phone;
    private String notes;
    private String requestId;
}
