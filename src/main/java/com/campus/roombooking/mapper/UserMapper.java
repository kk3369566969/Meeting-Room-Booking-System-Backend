package com.campus.roombooking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.roombooking.entity.User;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户表数据访问。
 */
public interface UserMapper extends BaseMapper<User> {

    /** 学工号是否已被其他「已通过核验」的账号占用。 */
    @Select("SELECT COUNT(1) FROM users WHERE student_no = #{studentNo} AND verification = 'approved' AND id <> #{excludeUserId}")
    int countVerifiedStudentNo(@Param("studentNo") String studentNo, @Param("excludeUserId") String excludeUserId);
}
