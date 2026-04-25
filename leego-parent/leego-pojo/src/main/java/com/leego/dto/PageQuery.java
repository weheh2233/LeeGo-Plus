package com.leego.dto;

import lombok.Data;

@Data
public class PageQuery {
    private Integer pageNum = 1;

    private Integer pageSize = 10;

    public Integer getPageNum() {
        if (pageNum == null || pageNum < 1) {
            return 1;
        }
        return pageNum;
    }

    public Integer getPageSize() {
        if (pageSize == null || pageSize < 1) {
            return 10;
        }
        if (pageSize > 100) {
            return 100;
        }
        return pageSize;
    }
}
