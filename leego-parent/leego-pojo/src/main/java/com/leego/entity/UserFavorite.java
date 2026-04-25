package com.leego.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserFavorite implements Serializable {

    private Long id;

    private Long userId;

    private Long productId;

    private String productName;

    private String productImage;

    private LocalDateTime createdAt;
}
