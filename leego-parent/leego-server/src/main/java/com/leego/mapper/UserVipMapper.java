package com.leego.mapper;

import com.leego.entity.UserVip;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserVipMapper {

    @Select("""
        SELECT id,
               user_id AS userId,
               status,
               start_at AS startAt,
               expires_at AS expiresAt,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM user_vip
        WHERE user_id = #{userId}
        """)
    UserVip selectByUserId(@Param("userId") Long userId);

    @Insert("""
        INSERT INTO user_vip (user_id, status, start_at, expires_at)
        VALUES (#{userId}, #{status}, #{startAt}, #{expiresAt})
        ON DUPLICATE KEY UPDATE
            status = VALUES(status),
            start_at = VALUES(start_at),
            expires_at = VALUES(expires_at),
            updated_at = NOW()
        """)
    int upsert(UserVip userVip);
}
