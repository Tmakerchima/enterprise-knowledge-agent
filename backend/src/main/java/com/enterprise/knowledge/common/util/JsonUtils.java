// 这个文件放在公共工具类文件夹里
package com.enterprise.knowledge.common.util;

// 引入 Jackson JSON 转换工具和 Spring 组件标签
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

// 注册成 Spring 托管组件，其他地方需要转 JSON 时直接注入就能用
@Component
// JSON 翻译官，负责在 Java 对象和 JSON 字符串之间互相转换
public class JsonUtils {
    // Jackson 提供的核心翻译引擎
    private final ObjectMapper objectMapper;

    // 构造方法：由 Spring 自动把配置好的翻译引擎递进来
    public JsonUtils(ObjectMapper objectMapper) {
        // 把翻译引擎保存起来备用
        this.objectMapper = objectMapper;
    }

    // 把任意 Java 对象打包成 JSON 字符串
    public String toJson(Object value) {
        // 如果传进来是空的，直接返回 null 省得报错
        if (value == null) {
            // 原样返回空值
            return null;
        }
        // 尝试执行序列化转换
        try {
            // 调用引擎把对象写成一串 JSON 文本
            return objectMapper.writeValueAsString(value);
        // 如果对象结构有问题导致转不成 JSON
        } catch (JsonProcessingException e) {
            // 包装成运行时异常往上抛，让调用方知道出问题了
            throw new IllegalStateException("Failed to serialize JSON", e);
        }
    }

    // 把 JSON 字符串还原成指定类型的 Java 对象
    public <T> T fromJson(String json, Class<T> clazz) {
        // 如果字符串是空的或全是空格，就没东西可还原
        if (json == null || json.isBlank()) {
            // 直接返回 null
            return null;
        }
        // 尝试把 JSON 读成对象
        try {
            // 按目标类的样子把 JSON 组装回 Java 对象
            return objectMapper.readValue(json, clazz);
        // 如果 JSON 格式不对、和目标类对不上号
        } catch (JsonProcessingException e) {
            // 抛出清晰的错误提示，说明转哪个类失败了
            throw new IllegalStateException("Failed to deserialize JSON into " + clazz.getSimpleName(), e);
        }
    }

    // 把 JSON 字符串还原成带泛型的复杂对象（比如 List<String> 或 Map）
    public <T> T fromJson(String json, TypeReference<T> typeRef) {
        // 如果字符串是空的或全是空格，直接放弃解析
        if (json == null || json.isBlank()) {
            // 直接返回 null
            return null;
        }
        // 尝试按复杂泛型蓝图来解析
        try {
            // 借助 TypeReference 告诉引擎泛型里面的真实类型
            return objectMapper.readValue(json, typeRef);
        // 如果 JSON 格式损坏导致解析失败
        } catch (JsonProcessingException e) {
            // 抛出反序列化失败异常
            throw new IllegalStateException("Failed to deserialize JSON", e);
        }
    }
}
