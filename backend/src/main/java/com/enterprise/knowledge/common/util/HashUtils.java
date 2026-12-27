// 这个文件放在公共工具类文件夹里
package com.enterprise.knowledge.common.util;

// 引入字符编码、加密摘要算法和十六进制转换工具
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

// 哈希指纹工具类，给任何文字或文件算出一串独一无二的“数字指纹”
public final class HashUtils {
    // 私有化构造方法，不让别人创建对象，直接用静态方法就行
    private HashUtils() {}

    // 把一堆字节数据算成 64 位长的 SHA-256 十六进制指纹
    public static String sha256Hex(byte[] bytes) {
        // 尝试运行指纹计算，因为 Java 要求必须防备算法不存在的情况
        try {
            // 领一台 SHA-256 指纹生成器
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // 算出字节指纹，再转成人类能读懂的 0-9 和 a-f 字符串
            return HexFormat.of().formatHex(digest.digest(bytes));
        // 如果这台电脑的 Java 竟然没有 SHA-256 算法
        } catch (NoSuchAlgorithmException e) {
            // 直接报错停下，因为没有它系统没法正常工作
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    // 方便版：直接给一段字符串文字算出 SHA-256 指纹
    public static String sha256Hex(String input) {
        // 如果是 null 就当空字符串，先按 UTF-8 转成字节再算指纹
        return sha256Hex((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
    }
}
