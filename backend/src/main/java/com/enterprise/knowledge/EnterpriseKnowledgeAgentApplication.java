package com.enterprise.knowledge;

// 导入 Spring Boot 启动器和配置扫描工具箱
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

// 声明这是整个后端程序的主启动类，并自动扫描配置文件
@SpringBootApplication
@ConfigurationPropertiesScan
public class EnterpriseKnowledgeAgentApplication {

    // 程序总入口，像按下游戏机开机键一样启动整个后端
    public static void main(String[] args) {
        // 把启动权交给 Spring Boot，让它把网页接口和数据库全跑起来
        SpringApplication.run(EnterpriseKnowledgeAgentApplication.class, args);
    }
}
