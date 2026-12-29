package com.macro.mall.ai;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * mall-ai 应用启动入口。
 * 扫描 com.macro.mall 根包以复用 common/security 的组件，
 * MapperScan 同时覆盖 mall-mbg 生成代码与 AI 线新增表 Mapper。
 */
@SpringBootApplication(scanBasePackages = "com.macro.mall")
@EnableScheduling
@MapperScan({"com.macro.mall.mapper", "com.macro.mall.ai.mapper"})
public class MallAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(MallAiApplication.class, args);
    }
}
