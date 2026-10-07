package com.leego.mapper;

import com.leego.entity.UserSearchRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserSearchRecordMapper {
    
    int insert(UserSearchRecord record);

    UserSearchRecord selectByQueryIdAndUserId(@Param("queryId") String queryId,
                                               @Param("userId") Long userId);

    List<UserSearchRecord> selectPageByUserId(@Param("userId") Long userId,
                                               @Param("offset") Integer offset,
                                               @Param("pageSize") Integer pageSize);

    long countByUserId(@Param("userId") Long userId);

    int deleteByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * 检查用户是否已有相同的搜索记录
     *
     * @param userId  用户ID
     * @param keyword 搜索关键词
     * @return 记录数（0表示不存在，1表示已存在）
     */
    int countByUserIdAndKeyword(@Param("userId") Long userId, @Param("keyword") String keyword);

    /**
     * 删除用户所有浏览历史
     *
     * @param userId 用户ID
     * @return 删除的记录数
     */
    int deleteAllByUserId(@Param("userId") Long userId);

    /**
     * 用户在某次分析中完成追问后，刷新原搜索记录的历史排序时间。
     *
     * @param analysisId 分析ID
     * @param userId 用户ID
     * @return 更新的搜索记录数；历史已删除时可能为0
     */
    int touchLastActiveByAnalysisIdAndUserId(@Param("analysisId") String analysisId,
                                             @Param("userId") Long userId);
}
