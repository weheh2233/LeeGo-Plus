package com.leego.service;



import com.leego.dto.AddFavoriteDTO;
import com.leego.dto.PageQuery;
import com.leego.result.PageResult;
import com.leego.vo.FavoriteIdVO;

import java.util.List;

/**
 * 用户收藏服务接口
 */
public interface UserFavoriteService {

    /**
     * 新增收藏
     *
     * @param addFavoriteDTO 收藏请求参数
     * @param tokenUserId Token中解析的用户ID
     * @return 收藏记录ID
     */
    FavoriteIdVO addFavorite(AddFavoriteDTO addFavoriteDTO, Long tokenUserId);

    /**
     * 取消收藏（精准删除）
     *
     * @param favoriteId 收藏记录ID
     * @param tokenUserId Token中解析的用户ID
     */
    void cancelFavorite(Long favoriteId, Long tokenUserId);

    /**
     * 获取收藏列表（用户隔离查询）
     *
     * @param pageQuery 分页参数
     * @param tokenUserId Token中解析的用户ID
     * @return 分页收藏列表
     */
    PageResult<FavoriteIdVO> getFavoriteList(PageQuery pageQuery, Long tokenUserId);

    /**
     * 查询用户已收藏的商品 ID，供前端标记收藏按钮。
     */
    List<Long> listFavoriteIds(Long tokenUserId);
}
