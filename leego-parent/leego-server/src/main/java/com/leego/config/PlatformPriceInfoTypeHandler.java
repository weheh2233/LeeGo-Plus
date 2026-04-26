package com.leego.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.entity.UserFavorite;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/**
 * MyBatis PlatformPriceInfo列表类型处理器
 * 用于处理MySQL JSON字段与UserFavorite.PlatformPriceInfo列表之间的转换
 */
@MappedTypes(List.class)
@MappedJdbcTypes(JdbcType.VARCHAR)
public class PlatformPriceInfoTypeHandler extends BaseTypeHandler<List<UserFavorite.PlatformPriceInfo>> {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, List<UserFavorite.PlatformPriceInfo> parameter, JdbcType jdbcType) throws SQLException {
        try {
            if (parameter == null) {
                ps.setNull(i, JdbcType.VARCHAR.TYPE_CODE);
            } else {
                // 将List对象转换为JSON字符串
                String json = objectMapper.writeValueAsString(parameter);
                ps.setString(i, json);
            }
        } catch (JsonProcessingException e) {
            throw new SQLException("Error converting PlatformPriceInfo List to JSON string", e);
        }
    }

    @Override
    public List<UserFavorite.PlatformPriceInfo> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parseJson(rs.getString(columnName));
    }

    @Override
    public List<UserFavorite.PlatformPriceInfo> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parseJson(rs.getString(columnIndex));
    }

    @Override
    public List<UserFavorite.PlatformPriceInfo> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parseJson(cs.getString(columnIndex));
    }

    /**
     * 解析JSON字符串为PlatformPriceInfo列表
     */
    private List<UserFavorite.PlatformPriceInfo> parseJson(String json) throws SQLException {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            // 使用TypeReference来指定具体的类型
            return objectMapper.readValue(json, 
                new TypeReference<List<UserFavorite.PlatformPriceInfo>>() {});
        } catch (JsonProcessingException e) {
            throw new SQLException("Error parsing JSON string to PlatformPriceInfo List", e);
        }
    }
}
