package com.leego.mapper;

import com.leego.entity.UserFeedback;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UserFeedbackMapper {

    /**
     * 插入用户反馈记录
     *
     * @param feedback 反馈对象
     * @return 影响行数
     */
    @Insert("<script>" +
            "INSERT INTO user_feedback " +
            "<trim prefix='(' suffix=')' suffixOverrides=','>" +
            "user_id, feedback_type, content, status, created_at," +
            "<if test='productId != null'>product_id,</if>" +
            "</trim>" +
            "<trim prefix='VALUES (' suffix=')' suffixOverrides=','>" +
            "#{userId}, #{feedbackType}, #{content}, 0, NOW()," +
            "<if test='productId != null'>#{productId},</if>" +
            "</trim>" +
            "</script>")
    int insert(UserFeedback feedback);
}
