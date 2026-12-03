package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 头像更新入参：data:image/(png|jpeg);base64,... 且解码后 ≤64KB。
 */
@Data
public class AvatarUpdateDTO {

    private String avatarUrl;
}
