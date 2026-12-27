// 声明这个文件属于系统配置模块
package com.enterprise.knowledge.config;

// 引入 Spring 配置注解、异步开关和线程池工具
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

// 后台小工人调度中心：开启异步能力，让耗时任务悄悄在后台跑，不卡住页面
@Configuration
@EnableAsync
public class AsyncConfig {

    // 专门负责解析上传文档的后台小工人团队
    @Bean(name = "ingestionTaskExecutor")
    public Executor ingestionTaskExecutor() {
        // 创建一个可管理的线程池小队
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // 平时常驻 2 名小工人随时待命
        executor.setCorePoolSize(2);
        // 特别忙的时候最多扩编到 3 名小工人
        executor.setMaxPoolSize(3);
        // 排队等候区最多可以放 500 个待解析的文档任务
        executor.setQueueCapacity(500);
        // 如果排队区也爆满了，就让派活的人自己顺手干，绝不丢任务
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // 给这批小工人起名字前缀，看日志一眼就能认出他们
        executor.setThreadNamePrefix("doc-ingest-");
        // 正式启动这支小工人队伍
        executor.initialize();
        // 把建好的线程池交给 Spring 管理
        return executor;
    }

    // 专门负责 AI 聊天实时打字机推送的后台小工人团队
    @Bean(name = "streamTaskExecutor")
    public Executor streamTaskExecutor() {
        // 创建另一支专门服务聊天流式输出的线程池
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // 平时常驻 4 名小工人，保证多人同时聊天也流畅
        executor.setCorePoolSize(4);
        // 聊天高峰期最多扩编到 16 名小工人
        executor.setMaxPoolSize(16);
        // 等候区最多排 200 个聊天推送任务
        executor.setQueueCapacity(200);
        // 忙到排不下时让发起请求的线程自己顶上，保证不报错丢消息
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // 给聊天线程贴上“chat-stream-”标签，方便排查问题
        executor.setThreadNamePrefix("chat-stream-");
        // 正式启动聊天线程池
        executor.initialize();
        // 返回给 Spring 统一调度
        return executor;
    }
}
