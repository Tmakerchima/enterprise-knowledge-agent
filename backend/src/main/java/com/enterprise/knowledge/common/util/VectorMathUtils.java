// 这个文件放在公共工具类文件夹里
package com.enterprise.knowledge.common.util;

// 引入列表集合工具
import java.util.List;

// 向量数学计算器，帮 AI 比较两段文字的“意思有多像”
public final class VectorMathUtils {
    // 私有化构造方法，纯工具类不需要 new 实例
    private VectorMathUtils() {}

    // 计算两个向量的余弦相似度，结果越接近 1 说明两段话意思越像
    public static double cosineSimilarity(double[] a, double[] b) {
        // 如果有一个向量是空的，或者长度对不上，就没法比较直接算 0 分
        if (a == null || b == null || a.length == 0 || a.length != b.length) {
            // 返回 0.0 表示毫不相似
            return 0.0;
        }
        // 准备累加点积（对应位置相乘再相加）
        double dot = 0.0;
        // 准备累加向量 a 每个数的平方，用来算它的长度
        double normA = 0.0;
        // 准备累加向量 b 每个数的平方，用来算它的长度
        double normB = 0.0;
        // 遍历向量的每一个数字坐标
        for (int i = 0; i < a.length; i++) {
            // 对应位置相乘，加进点积里
            dot += a[i] * b[i];
            // 累加向量 a 的平方和
            normA += a[i] * a[i];
            // 累加向量 b 的平方和
            normB += b[i] * b[i];
        }
        // 算出两个向量长度的乘积，作为分母
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        // 防止除以 0（太接近 0 就算没法比较）
        if (denom <= 1e-12) {
            // 返回 0.0 避免出现无穷大或 NaN
            return 0.0;
        }
        // 点积除以长度乘积，就是最终的相似度得分
        return dot / denom;
    }

    // 把向量缩放成总长度为 1 的“单位向量”，方便统一比大小
    public static double[] normalize(double[] vector) {
        // 准备累加每个数字的平方
        double norm = 0.0;
        // 把向量里每个数字依次取出来算平方和
        for (double v : vector) {
            // 累加当前数字的平方
            norm += v * v;
        }
        // 开平方根，得到这个向量原来的总长度
        norm = Math.sqrt(norm);
        // 如果长度几乎是 0，就没法缩小，直接原样退回
        if (norm <= 1e-12) {
            // 返回原向量防止除以 0
            return vector;
        }
        // 准备一个同样大小的新数组放缩放后的结果
        double[] out = new double[vector.length];
        // 逐个数字除以总长度，把向量缩放到长度恰好为 1
        for (int i = 0; i < vector.length; i++) {
            // 计算归一化后的第 i 个数字
            out[i] = vector[i] / norm;
        }
        // 返回整理好的单位向量
        return out;
    }

    // 把数字数组拼成 "[0.1,0.2,0.3]" 这种 pgvector 数据库认得的文本格式
    public static String toPgVectorLiteral(double[] vector) {
        // 提前准备一块够大的拼字板，减少频繁扩容
        StringBuilder sb = new StringBuilder(vector.length * 10);
        // 先写上左方括号
        sb.append('[');
        // 把每个小数依次粘进字符串里
        for (int i = 0; i < vector.length; i++) {
            // 除了第一个数字，其他数字前面都要加逗号隔开
            if (i > 0) {
                // 补上分隔用的逗号
                sb.append(',');
            }
            // 把当前小数拼上去
            sb.append(vector[i]);
        }
        // 最后写上右方括号封口
        sb.append(']');
        // 把拼好的整串文字交出去
        return sb.toString();
    }

    // 把向量转成 JSON 数组字符串（格式和上面完全一样）
    public static String toJsonArray(double[] vector) {
        // 直接复用拼括号逗号的方法
        return toPgVectorLiteral(vector);
    }

    // 把 "[0.1,0.2,0.3]" 这样的文字还原成 double 小数数组
    public static double[] parseVectorJson(String json) {
        // 如果文字是空的或只有空格，就返回一个空数组
        if (json == null || json.isBlank()) {
            // 返回长度为 0 的空数组
            return new double[0];
        }
        // 去掉字符串头尾多余的空格
        String trimmed = json.trim();
        // 如果开头有左方括号，就把它剪掉
        if (trimmed.startsWith("[")) {
            // 从下标 1 开始截取，去掉 '['
            trimmed = trimmed.substring(1);
        }
        // 如果结尾有右方括号，也把它剪掉
        if (trimmed.endsWith("]")) {
            // 截到倒数第二个字符，去掉 ']'
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        // 剪完括号后要是空了，也直接返回空数组
        if (trimmed.isBlank()) {
            // 返回长度为 0 的空数组
            return new double[0];
        }
        // 按逗号把一长串切成一个个数字小片段
        String[] parts = trimmed.split(",");
        // 建一个同样大小的数组准备装转换后的小数
        double[] result = new double[parts.length];
        // 把每个文本片段逐个翻译成真正的 double 小数
        for (int i = 0; i < parts.length; i++) {
            // 去掉空格后转成小数放进结果数组
            result[i] = Double.parseDouble(parts[i].trim());
        }
        // 返回解析好的向量数组
        return result;
    }

    // 把包装类型的 List<Double> 转成更轻快的基础类型 double[] 数组
    public static double[] toDoubleArray(List<Double> list) {
        // 建一个和列表一样长的基础小数数组
        double[] arr = new double[list.size()];
        // 挨个把列表里的数字搬到数组里
        for (int i = 0; i < list.size(); i++) {
            // 取出第 i 个小数存进数组
            arr[i] = list.get(i);
        }
        // 返回转换好的基础数组
        return arr;
    }
}
