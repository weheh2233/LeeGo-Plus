package com.leego.leegoweb;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.leego")
@MapperScan("com.leego.mapper")
public class LeegoWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(LeegoWebApplication.class, args);
    }

}
