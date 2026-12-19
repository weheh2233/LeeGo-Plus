package com.leego.controller;



import com.leego.dto.AddFavoriteDTO;
import com.leego.dto.PageQuery;
import com.leego.result.PageResult;
import com.leego.result.Result;
import com.leego.service.UserFavoriteService;
import com.leego.vo.FavoriteIdVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户收藏控制器
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class UserFavoriteController {

    private final UserFavoriteService userFavoriteService;

    /**
     * 当前用户已收藏的商品 ID，供列表页标记收藏按钮。
     */
    @GetMapping("/favorite/ids")
    public Result<List<Long>> favoriteIds(HttpServletRequest request) {
        Long tokenUserId = (Long) request.getAttribute("userId");
        return Result.success(userFavoriteService.listFavoriteIds(tokenUserId));
    }

    /**
     * 新增收藏（商品快照存储）
     *
     * @param addFavoriteDTO 收藏请求参数
     * @param request HTTP请求（用于获取Token中的用户ID）
     * @return 收藏记录ID
     */
    @PostMapping("/favorite")
    public Result<FavoriteIdVO> addFavorite(@Valid @RequestBody AddFavoriteDTO addFavoriteDTO,
                                            HttpServletRequest request) {
        // 从Token中解析用户ID
        Long tokenUserId = (Long) request.getAttribute("userId");

        FavoriteIdVO vo = userFavoriteService.addFavorite(addFavoriteDTO, tokenUserId);

        return Result.success("收藏成功", vo);
    }

    /**
     * 取消收藏（精准删除）
     *
     * @param favoriteId 收藏记录ID
     * @param request HTTP请求（用于获取Token中的用户ID）
     * @return 操作结果
     */
    @DeleteMapping("/favorite/{favoriteId}")
    public Result<Void> cancelFavorite(@PathVariable Long favoriteId, HttpServletRequest request) {
        // 从Token中解析用户ID
        Long tokenUserId = (Long) request.getAttribute("userId");

        userFavoriteService.cancelFavorite(favoriteId, tokenUserId);

        return Result.success("取消收藏成功", null);
    }

    /**
     * 获取收藏列表（用户隔离查询）
     *
     * @param pageQuery 分页参数
     * @param request HTTP请求（用于获取Token中的用户ID）
     * @return 分页收藏列表
     */
    @GetMapping("/favorite/list")
    public Result<PageResult<FavoriteIdVO>> getFavoriteList(@Valid PageQuery pageQuery,
                                                             HttpServletRequest request) {
        // 从Token中解析用户ID
        Long tokenUserId = (Long) request.getAttribute("userId");

        PageResult<FavoriteIdVO> pageResult = userFavoriteService.getFavoriteList(pageQuery, tokenUserId);

        return Result.success(pageResult);
    }
}
