package com.leego.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "leego.jwt")
public class JwtProperties {

    private String secretKey = "leego-secret-key-for-jwt-token-generation-2026";

    private Long ttl = 604800000L;

    private String tokenName = "Authorization";
}
