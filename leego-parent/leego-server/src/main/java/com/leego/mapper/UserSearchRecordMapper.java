package com.leego.mapper;

import com.leego.entity.UserSearchRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserSearchRecordMapper {
    
    int insert(UserSearchRecord record);

    List<UserSearchRecord> selectPageByUserId(@Param("userId") Long userId,
                                               @Param("offset") Integer offset,
                                               @Param("pageSize") Integer pageSize);

    long countByUserId(@Param("userId") Long userId);

    int deleteByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * 删除用户所有浏览历史
     *
     * @param userId 用户ID
     * @return 删除的记录数
     */
    int deleteAllByUserId(@Param("userId") Long userId);
}
