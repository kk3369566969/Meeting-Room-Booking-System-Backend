package com.campus.roombooking.common.util;

/**
 * 地理距离计算。
 *
 * <p>签到只做「是否在同一栋楼附近」的判断，用 Haversine 球面距离即可，
 * 不做大地基准转换——调用方必须保证两个坐标同属 GCJ-02。</p>
 */
public final class GeoUtils {

    /** 地球平均半径（米）。 */
    private static final double EARTH_RADIUS_METERS = 6_371_000d;

    private GeoUtils() {
    }

    /**
     * 两点间球面距离。
     *
     * @return 米，已四舍五入到整数
     */
    public static int distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        double radLat1 = Math.toRadians(lat1);
        double radLat2 = Math.toRadians(lat2);
        double deltaLat = radLat2 - radLat1;
        double deltaLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(radLat1) * Math.cos(radLat2)
                * Math.sin(deltaLng / 2) * Math.sin(deltaLng / 2);
        double c = 2 * Math.asin(Math.min(1d, Math.sqrt(a)));
        return (int) Math.round(EARTH_RADIUS_METERS * c);
    }
}
