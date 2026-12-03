package com.campus.roombooking.common.util;

import java.util.UUID;

/**
 * 主键生成。表主键都是 VARCHAR(191)，统一用 UUID，避免自增 ID 暴露业务量。
 */
public final class Ids {

    private Ids() {
    }

    public static String uuid() {
        return UUID.randomUUID().toString();
    }
}
