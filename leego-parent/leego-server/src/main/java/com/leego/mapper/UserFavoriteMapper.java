package com.leego.mapper;



import com.leego.entity.UserFavorite;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户收藏Mapper接口
 */
@Mapper
public interface UserFavoriteMapper {

    /**
     * 插入收藏记录
     *
     * @param userFavorite 收藏对象
     * @return 影响行数
     */
    int insert(UserFavorite userFavorite);

    /**
     * 查询是否已收藏
     *
     * @param userId 用户ID
     * @param productId 商品ID
     * @return 收藏记录，不存在返回null
     */
    UserFavorite selectByUserIdAndProductId(@Param("userId") Long userId, @Param("productId") Long productId);

    /**
     * 根据收藏ID和用户ID删除收藏记录（精准删除，防止越权）
     *
     * @param favoriteId 收藏记录ID
     * @param userId 用户ID
     * @return 影响行数
     */
    int deleteByIdAndUserId(@Param("favoriteId") Long favoriteId, @Param("userId") Long userId);

    /**
     * 分页查询用户的收藏列表
     *
     * @param userId 用户ID
     * @param offset 偏移量
     * @param pageSize 每页条数
     * @return 收藏记录列表
     */
    List<UserFavorite> selectPageByUserId(@Param("userId") Long userId,
                                          @Param("offset") Integer offset,
                                          @Param("pageSize") Integer pageSize);

    /**
     * 统计用户的收藏总数
     *
     * @param userId 用户ID
     * @return 收藏总数
     */
    long countByUserId(@Param("userId") Long userId);

    /**
     * 查询用户收藏的商品 ID，用于前端标记收藏状态。
     */
    List<Long> selectProductIdsByUserId(@Param("userId") Long userId);
}
