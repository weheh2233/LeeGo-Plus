package com.leego.mapper;

import com.leego.entity.UserSearchRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UserSearchRecordMapper {
    
    int insert(UserSearchRecord record);
}
