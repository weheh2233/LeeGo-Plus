package com.leego.mapper;



import com.leego.entity.UserFeedback;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserFeedbackMapper {

    /**
     * 插入用户反馈记录
     *
     * @param feedback 反馈对象
     * @return 影响行数
     */
    @Insert("INSERT INTO user_feedback (user_id, product_id, feedback_type, content, status, created_at)" +
            "        VALUES (#{userId}, #{productId}, #{feedbackType}, #{content}, 0, NOW())")
    int insert(UserFeedback feedback);
}
