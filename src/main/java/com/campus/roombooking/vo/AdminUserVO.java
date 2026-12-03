package com.campus.roombooking.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 管理员用户列表视图：带当前限制与最近 5 条限制历史，有生效限制的排在前面。
 */
@Data
public class AdminUserVO {

    private String id;
    private String name;
    private String studentNo;
    private String identityType;
    private String identityText;
    private String verification;
    @JsonProperty("isAdmin")
    private boolean isAdmin;
    private PunishmentVO punishment;
    private List<PunishmentVO> history;
}
