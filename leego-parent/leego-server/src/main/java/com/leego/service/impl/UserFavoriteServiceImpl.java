package com.leego.service.impl;


import com.leego.constant.ResultCode;
import com.leego.dto.AddFavoriteDTO;
import com.leego.dto.PageQuery;
import com.leego.entity.UserFavorite;
import com.leego.exception.BusinessException;
import com.leego.mapper.UserFavoriteMapper;
import com.leego.result.PageResult;
import com.leego.service.UserFavoriteService;
import com.leego.vo.FavoriteIdVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 用户收藏服务实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserFavoriteServiceImpl implements UserFavoriteService {

    private final UserFavoriteMapper userFavoriteMapper;
    @Autowired
    private com.leego.mapper.ProductMapper productMapper;
    
    /**
     * 新增收藏
     *
     * @param addFavoriteDTO 收藏请求参数
     * @param tokenUserId Token中解析的用户ID
     * @return 收藏记录ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FavoriteIdVO addFavorite(AddFavoriteDTO addFavoriteDTO, Long tokenUserId) {
        if (addFavoriteDTO == null || addFavoriteDTO.getProductId() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        Long requestUserId = parseUserId(addFavoriteDTO.getUserId());
        if (!requestUserId.equals(tokenUserId)) {
            log.warn("用户ID校验失败: requestUserId={}, tokenUserId={}", requestUserId, tokenUserId);
            throw new BusinessException(403, "用户身份验证失败");
        }

        UserFavorite existingFavorite = userFavoriteMapper.selectByUserIdAndProductId(
                tokenUserId,
                addFavoriteDTO.getProductId()
        );

        if (existingFavorite != null) {
            log.info("商品已收藏，无需重复添加: userId={}, productId={}", tokenUserId, addFavoriteDTO.getProductId());
            throw new BusinessException(400, "该商品已在收藏夹中");
        }

        // 优先使用 DTO 中的商品信息（支持 RAG 返回的非数据库商品）
        String productName = addFavoriteDTO.getProductName();
        String productImage = addFavoriteDTO.getProductImage();
        java.math.BigDecimal productPrice = addFavoriteDTO.getProductPrice();
        List<AddFavoriteDTO.PlatformPriceDTO> productPlatforms = addFavoriteDTO.getProductPlatforms();
        
        // 验证必填字段
        if (productPrice == null) {
            log.warn("商品价格不能为空: productId={}", addFavoriteDTO.getProductId());
            throw new BusinessException(400, "商品价格不能为空");
        }
        
        if (productName == null || productName.isEmpty()) {
            log.warn("商品名称不能为空: productId={}", addFavoriteDTO.getProductId());
            throw new BusinessException(400, "商品名称不能为空");
        }
        
        if (productImage == null || productImage.isEmpty()) {
            log.warn("商品图片不能为空: productId={}", addFavoriteDTO.getProductId());
            throw new BusinessException(400, "商品图片不能为空");
        }
        
        // 验证平台价格信息
        if (productPlatforms == null || productPlatforms.isEmpty()) {
            log.warn("商品平台价格信息不能为空: productId={}", addFavoriteDTO.getProductId());
            throw new BusinessException(400, "商品平台价格信息不能为空");
        }

        // 将 DTO 转换为实体类的内部类
        List<UserFavorite.PlatformPriceInfo> platformPriceInfos = productPlatforms.stream()
                .map(dto -> UserFavorite.PlatformPriceInfo.builder()
                        .platform(dto.getPlatform())
                        .shopName(dto.getShopName())
                        .price(dto.getPrice())
                        .build())
                .collect(Collectors.toList());

        UserFavorite userFavorite = UserFavorite.builder()
                .userId(tokenUserId)
                .productId(addFavoriteDTO.getProductId())
                .productName(productName)
                .productImage(productImage)
                .productPrice(productPrice)
                .productPlatforms(platformPriceInfos)
                .build();

        int rows = userFavoriteMapper.insert(userFavorite);

        if (rows <= 0) {
            log.error("收藏插入失败: userId={}, productId={}", tokenUserId, addFavoriteDTO.getProductId());
            throw new BusinessException(500, "收藏失败，请稍后重试");
        }

        log.info("收藏成功: userId={}, productId={}, productName={}",
                tokenUserId, addFavoriteDTO.getProductId(), productName);

        return FavoriteIdVO.builder()
                .favoriteId(userFavorite.getId())
                .userId(String.valueOf(tokenUserId))
                .productId(addFavoriteDTO.getProductId())
                .productName(productName)
                .mainImage(productImage)
                .productPrice(productPrice)
                .favoritedAt(userFavorite.getCreatedAt())
                .build();
    }

    /**
     * 取消收藏（精准删除）
     *
     * @param favoriteId 收藏记录ID
     * @param tokenUserId Token中解析的用户ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelFavorite(Long favoriteId, Long tokenUserId) {
        if (favoriteId == null || favoriteId <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        int rows = userFavoriteMapper.deleteByIdAndUserId(favoriteId, tokenUserId);

        if (rows <= 0) {
            log.warn("取消收藏失败，记录不存在或无权限: productId={}, userId={}", favoriteId, tokenUserId);
            throw new BusinessException(404, "收藏记录不存在或无权限操作");
        }

        log.info("取消收藏成功: productId={}, userId={}", favoriteId, tokenUserId);
    }

    /**
     * 获取收藏列表（用户隔离查询）
     *
     * @param pageQuery 分页参数
     * @param tokenUserId Token中解析的用户ID
     * @return 分页收藏列表
     */
    @Override
    public PageResult<FavoriteIdVO> getFavoriteList(PageQuery pageQuery, Long tokenUserId) {
        // 1. 参数校验
        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        // 2. 计算分页偏移量
        Integer pageNum = pageQuery.getPageNum();
        Integer pageSize = pageQuery.getPageSize();
        Integer offset = (pageNum - 1) * pageSize;

        // 3. 查询收藏总数
        long total = userFavoriteMapper.countByUserId(tokenUserId);

        // 4. 分页查询收藏列表
        List<UserFavorite> favorites = userFavoriteMapper.selectPageByUserId(tokenUserId, offset, pageSize);

        // 5. 转换为VO对象（返回完整字段）
        List<FavoriteIdVO> records = favorites.stream()
                .map(this::convertToFavoriteVO)
                .collect(Collectors.toList());

        log.info("查询收藏列表成功: userId={}, total={}, pageNum={}, pageSize={}",
                tokenUserId, total, pageNum, pageSize);

        // 6. 返回分页结果
        return new PageResult<>(total, records);
    }

    /**
     * 将UserFavorite实体转换为FavoriteIdVO
     *
     * @param favorite 收藏实体
     * @return 收藏VO
     */
    private FavoriteIdVO convertToFavoriteVO(UserFavorite favorite) {
        // 将实体的 PlatformPriceInfo 转换为 VO 的 PlatformPriceVO
        List<FavoriteIdVO.PlatformPriceVO> platformPriceVOs = null;
        if (favorite.getProductPlatforms() != null && !favorite.getProductPlatforms().isEmpty()) {
            platformPriceVOs = favorite.getProductPlatforms().stream()
                    .map(info -> FavoriteIdVO.PlatformPriceVO.builder()
                            .platform(info.getPlatform())
                            .shopName(info.getShopName())
                            .price(info.getPrice())
                            .build())
                    .collect(Collectors.toList());
        }

        return FavoriteIdVO.builder()
                .favoriteId(favorite.getId())
                .userId(String.valueOf(favorite.getUserId()))
                .productId(favorite.getProductId())
                .productName(favorite.getProductName())
                .mainImage(favorite.getProductImage())
                .productPrice(favorite.getProductPrice())
                .productPlatforms(platformPriceVOs)
                .favoritedAt(favorite.getCreatedAt())
                .build();
    }

    /**
     * 解析用户ID字符串为Long类型
     *
     * @param userIdStr 用户ID字符串
     * @return 用户ID
     */
    private Long parseUserId(String userIdStr) {
        try {
            return Long.parseLong(userIdStr);
        } catch (NumberFormatException e) {
            log.error("用户ID格式错误: {}", userIdStr);
            throw new BusinessException(400, "用户ID格式错误");
        }
    }
}
