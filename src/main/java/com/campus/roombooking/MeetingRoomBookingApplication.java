package com.campus.roombooking;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 会议室预约系统后端启动类。
 *
 * <p>分层：controller（协议适配） → service（业务规则） → mapper（数据访问） → entity（表映射），
 * 业务规则只允许写在 service 层，controller 不出现判断逻辑。</p>
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
@MapperScan("com.campus.roombooking.mapper")
public class MeetingRoomBookingApplication {

    public static void main(String[] args) {
        SpringApplication.run(MeetingRoomBookingApplication.class, args);
    }
}
