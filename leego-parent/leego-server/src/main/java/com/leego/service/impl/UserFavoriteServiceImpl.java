package com.leego.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.constant.ResultCode;
import com.leego.dto.AddFavoriteDTO;
import com.leego.dto.PageQuery;
import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;
import com.leego.entity.UserFavorite;
import com.leego.exception.BusinessException;
import com.leego.mapper.PlatformPriceMapper;
import com.leego.mapper.ProductMapper;
import com.leego.mapper.UserFavoriteMapper;
import com.leego.result.PageResult;
import com.leego.service.UserFavoriteService;
import com.leego.vo.FavoriteIdVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户收藏服务实现类
 *
 * 安全设计：
 * - 只接收 productId，不信任客户端传递的商品信息
 * - 从 MySQL 查询商品事实数据生成可信快照
 * - userId 从 JWT Token 中获取
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserFavoriteServiceImpl implements UserFavoriteService {

    private final UserFavoriteMapper userFavoriteMapper;
    private final ProductMapper productMapper;
    private final PlatformPriceMapper platformPriceMapper;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 收藏 ID 集合缓存；MySQL 是事实来源，这里只做标记位缓存。 */
    private static final String FAVORITE_IDS_KEY = "fav:ids:";
    private static final Duration FAVORITE_IDS_TTL = Duration.ofMinutes(30);

    /**
     * 新增收藏
     *
     * @param addFavoriteDTO 收藏请求参数（只包含 productId）
     * @param tokenUserId Token中解析的用户ID
     * @return 收藏记录ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FavoriteIdVO addFavorite(AddFavoriteDTO addFavoriteDTO, Long tokenUserId) {
        // 1. 参数校验
        if (addFavoriteDTO == null || addFavoriteDTO.getProductId() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        Long productId = addFavoriteDTO.getProductId();

        // 2. 检查是否已收藏
        UserFavorite existingFavorite = userFavoriteMapper.selectByUserIdAndProductId(
            tokenUserId,
            productId
        );

        if (existingFavorite != null) {
            log.info("商品已收藏，无需重复添加: userId={}, productId={}", tokenUserId, productId);
            throw new BusinessException(400, "该商品已在收藏夹中");
        }

        // 3. 从 MySQL 查询商品事实数据（不信任客户端）
        Product product = productMapper.selectById(productId);
        if (product == null) {
            log.warn("商品不存在: productId={}", productId);
            throw new BusinessException(404, "商品不存在");
        }

        // 4. 查询商品的所有平台价格
        List<PlatformPrice> platformPrices = platformPriceMapper.selectByProductId(productId);
        if (platformPrices.isEmpty()) {
            log.warn("商品没有可用的平台报价: productId={}", productId);
            throw new BusinessException(400, "该商品暂无可用报价");
        }

        // 5. 计算最低价格
        BigDecimal minPrice = platformPrices.stream()
            .map(PlatformPrice::getPrice)
            .min(BigDecimal::compareTo)
            .orElse(BigDecimal.ZERO);

        // 6. 生成平台价格快照（JSON）
        String platformPricesJson = buildPlatformPricesJson(platformPrices);

        // 7. 创建收藏记录（使用 MySQL 的可信数据）
        UserFavorite userFavorite = UserFavorite.builder()
            .userId(tokenUserId)
            .productId(productId)
            .productName(product.getName())
            .productImage(product.getMainImage())
            .productPrice(minPrice)
            .productPlatforms(platformPricesJson)  // JSON 字符串
            .build();

        int rows = userFavoriteMapper.insert(userFavorite);

        if (rows <= 0) {
            log.error("收藏插入失败: userId={}, productId={}", tokenUserId, productId);
            throw new BusinessException(500, "收藏失败，请稍后重试");
        }

        log.info("收藏成功: userId={}, productId={}, productName={}, minPrice={}",
            tokenUserId, productId, product.getName(), minPrice);

        redisTemplate.delete(FAVORITE_IDS_KEY + tokenUserId);

        // 8. 返回结果
        return FavoriteIdVO.builder()
            .favoriteId(userFavorite.getId())
            .userId(String.valueOf(tokenUserId))
            .productId(productId)
            .productName(product.getName())
            .mainImage(product.getMainImage())
            .productPrice(minPrice)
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
            log.warn("取消收藏失败，记录不存在或无权限: favoriteId={}, userId={}", favoriteId, tokenUserId);
            throw new BusinessException(404, "收藏记录不存在或无权限操作");
        }

        log.info("取消收藏成功: favoriteId={}, userId={}", favoriteId, tokenUserId);
        redisTemplate.delete(FAVORITE_IDS_KEY + tokenUserId);
    }

    /**
     * 已收藏的商品 ID。先看 Redis Set，未命中再查库并回填；
     * 空集合用 "0" 占位，避免没有收藏的用户每次页面加载都回查数据库。
     */
    @Override
    public List<Long> listFavoriteIds(Long tokenUserId) {
        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        String key = FAVORITE_IDS_KEY + tokenUserId;
        Set<String> cached = redisTemplate.opsForSet().members(key);
        if (cached != null && !cached.isEmpty()) {
            return cached.stream()
                .map(Long::valueOf)
                .filter(id -> id > 0)
                .sorted()
                .toList();
        }

        List<Long> ids = userFavoriteMapper.selectProductIdsByUserId(tokenUserId);
        if (ids.isEmpty()) {
            redisTemplate.opsForSet().add(key, "0");
        } else {
            redisTemplate.opsForSet().add(key, ids.stream().map(String::valueOf).toArray(String[]::new));
        }
        redisTemplate.expire(key, FAVORITE_IDS_TTL);
        return ids;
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

        // 5. 转换为VO对象
        List<FavoriteIdVO> records = favorites.stream()
            .map(this::convertToFavoriteVO)
            .collect(Collectors.toList());

        log.info("查询收藏列表成功: userId={}, total={}, pageNum={}, pageSize={}",
            tokenUserId, total, pageNum, pageSize);

        // 6. 返回分页结果
        return new PageResult<>(total, records);
    }

    /**
     * 构建平台价格 JSON 字符串
     */
    private String buildPlatformPricesJson(List<PlatformPrice> platformPrices) {
        try {
            List<PlatformPriceSnapshot> snapshots = platformPrices.stream()
                .map(pp -> new PlatformPriceSnapshot(
                    pp.getPlatformId(),
                    pp.getShopName(),
                    pp.getPrice()
                ))
                .collect(Collectors.toList());

            return objectMapper.writeValueAsString(snapshots);
        } catch (JsonProcessingException e) {
            log.error("平台价格序列化失败", e);
            return "[]";
        }
    }

    /**
     * 将UserFavorite实体转换为FavoriteIdVO
     */
    private FavoriteIdVO convertToFavoriteVO(UserFavorite favorite) {
        return FavoriteIdVO.builder()
            .favoriteId(favorite.getId())
            .userId(String.valueOf(favorite.getUserId()))
            .productId(favorite.getProductId())
            .productName(favorite.getProductName())
            .mainImage(favorite.getProductImage())
            .productPrice(favorite.getProductPrice())
            .productPlatforms(parsePlatformPricesJson(favorite.getProductPlatforms()))
            .favoritedAt(favorite.getCreatedAt())
            .build();
    }

    /**
     * 解析平台价格 JSON
     */
    private List<FavoriteIdVO.PlatformPriceVO> parsePlatformPricesJson(String json) {
        if (json == null || json.isEmpty()) {
            return List.of();
        }

        try {
            List<PlatformPriceSnapshot> snapshots = objectMapper.readValue(
                json,
                objectMapper.getTypeFactory().constructCollectionType(List.class, PlatformPriceSnapshot.class)
            );

            return snapshots.stream()
                .map(s -> FavoriteIdVO.PlatformPriceVO.builder()
                    .platform(platformName(s.platformId))
                    .shopName(s.shopName)
                    .price(s.price)
                    .build())
                .collect(Collectors.toList());
        } catch (JsonProcessingException e) {
            log.error("解析平台价格 JSON 失败: {}", json, e);
            return List.of();
        }
    }

    private String platformName(Integer platformId) {
        if (platformId == null) {
            return "未知平台";
        }
        return switch (platformId) {
            case 1 -> "京东";
            case 2 -> "淘宝";
            case 3 -> "拼多多";
            case 4 -> "抖音";
            default -> "平台" + platformId;
        };
    }

    /**
     * 平台价格快照（用于 JSON 序列化）
     */
    private static class PlatformPriceSnapshot {
        public Integer platformId;
        public String shopName;
        public BigDecimal price;

        public PlatformPriceSnapshot() {}

        public PlatformPriceSnapshot(Integer platformId, String shopName, BigDecimal price) {
            this.platformId = platformId;
            this.shopName = shopName;
            this.price = price;
        }
    }
}
