package com.leego.mapper;

import com.leego.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UserMapper {
    
    User selectByUsername(@Param("username") String username);
    
    User selectByPhone(@Param("phone") String phone);
    
    User selectByEmail(@Param("email") String email);
    
    User selectById(@Param("id") Long id);
    
    int insert(User user);
    
    int updateById(User user);
    
    int deleteById(@Param("id") Long id);
}
