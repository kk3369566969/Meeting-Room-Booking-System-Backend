package com.campus.roombooking.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.entity.AdminGrant;
import com.campus.roombooking.entity.Room;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.AdminGrantMapper;
import com.campus.roombooking.mapper.RoomMapper;
import com.campus.roombooking.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 空库初始化：库里一个用户都没有时，写入 5 个会议室与演示账号。
 *
 * <p>只在「users 表为空」时执行，已有数据的环境不会被覆盖；
 * 生产环境可通过 booking.seed-on-empty=false 关闭。</p>
 */
@Slf4j
@Component
public class DataInitializer implements ApplicationRunner {

    private static final long SEEDED_AT = 1767225600000L; // 2026-01-01 00:00 +08:00
    private static final String LOCATION = "南湖校区综合楼七楼";
    private static final String OPEN = "08:00—22:00";
    /**
     * 签到定位基准点：华中师范大学南湖校区 · 教学实验综合楼（雄楚大道382号）。
     * 坐标系 GCJ-02，与 wx.getLocation({type:'gcj02'}) 一致；五间房同楼共用。
     * 与 database/mysql-init.sql 中的值必须保持一致。
     */
    private static final double LATITUDE = 30.5085480d;
    private static final double LONGITUDE = 114.3591840d;

    private final RoomMapper roomMapper;
    private final UserMapper userMapper;
    private final AdminGrantMapper adminGrantMapper;
    private final BookingProperties properties;

    public DataInitializer(RoomMapper roomMapper,
                           UserMapper userMapper,
                           AdminGrantMapper adminGrantMapper,
                           BookingProperties properties) {
        this.roomMapper = roomMapper;
        this.userMapper = userMapper;
        this.adminGrantMapper = adminGrantMapper;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isSeedOnEmpty()) {
            return;
        }
        Long users = userMapper.selectCount(null);
        Long rooms = roomMapper.selectCount(null);
        if ((users != null && users > 0) && (rooms != null && rooms > 0)) {
            return;
        }

        if (rooms == null || rooms == 0) {
            seedRooms();
        }
        if (users == null || users == 0) {
            seedUsers();
        }
        log.info("空库初始化完成：会议室 {} 个，演示账号 {} 个", roomMapper.selectCount(null), userMapper.selectCount(null));
    }

    private void seedRooms() {
        for (Room room : rooms()) {
            if (roomMapper.selectById(room.getId()) == null) {
                roomMapper.insert(room);
            }
        }
    }

    private void seedUsers() {
        for (User user : users()) {
            if (userMapper.selectById(user.getId()) == null) {
                userMapper.insert(user);
            }
        }
        if (adminGrantMapper.selectById("demo-admin") == null) {
            AdminGrant grant = new AdminGrant();
            grant.setUserId("demo-admin");
            grant.setSource("local-demo-seed");
            grant.setCreatedAt(SEEDED_AT);
            adminGrantMapper.insert(grant);
        }
    }

    /** 以设计稿为准的 5 个会议室。 */
    private List<Room> rooms() {
        return List.of(
                room("7060", 10, "屏幕"),
                room("7081", 10, "屏幕"),
                room("7091", 10, "屏幕"),
                room("7119", 100, "投影、音响、话筒"),
                room("7052", 40, "屏幕"));
    }

    private Room room(String id, int capacity, String equipment) {
        Room room = new Room();
        room.setId(id);
        room.setNumber(id);
        room.setCapacity(capacity);
        room.setLocation(LOCATION);
        room.setEquipment(equipment);
        room.setOpenTime(OPEN);
        room.setPhoto("/assets/meeting.png");
        room.setPhotoNote("原型示意图，非该房间实拍");
        room.setSettingsVersion("pixso-2026-11-23");
        room.setLatitude(LATITUDE);
        room.setLongitude(LONGITUDE);
        return room;
    }

    private List<User> users() {
        return List.of(
                user("demo-student", "student123", "测试学生甲", "DEMO-S001", "student", "approved", "13800000001"),
                user("demo-student2", "student123", "测试学生乙", "DEMO-S002", "student", "approved", "13800000002"),
                user("demo-teacher", "teacher123", "测试教师", "DEMO-T001", "teacher", "approved", "13800000003"),
                user("demo-admin", "admin123", "测试负责人", "DEMO-A001", "student", "approved", "13800000004"),
                user("demo-guest", "guest123", "", "", null, "unsubmitted", ""));
    }

    private User user(String id, String password, String name, String studentNo,
                      String identityType, String verification, String phone) {
        User user = new User();
        user.setId(id);
        user.setPassword(password);
        user.setName(name);
        user.setStudentNo(studentNo);
        user.setIdentityType(identityType);
        user.setVerification(verification);
        user.setPhone(phone);
        return user;
    }
}
