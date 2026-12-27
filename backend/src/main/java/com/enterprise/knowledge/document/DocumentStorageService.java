// 声明这个文件属于文档硬盘存储模块
package com.enterprise.knowledge.document;

// 引入系统配置、日志工具和 Java 硬盘文件操作类
import com.enterprise.knowledge.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

// 硬盘仓库管理员：把用户上传的原始文件安全放进每家公司独立的文件夹里，防止路径越界攻击
@Service
public class DocumentStorageService {

    // 用来记录文件删不掉等小状况的日志本
    private static final Logger log = LoggerFactory.getLogger(DocumentStorageService.class);
    // 所有上传文件统一存放的总仓库根目录
    private final Path baseDir;

    // 构造方法：启动时算出总仓库目录的绝对安全路径
    public DocumentStorageService(AppProperties appProperties) {
        // 把配置里的上传目录路径整理成标准绝对路径
        this.baseDir = Paths.get(appProperties.getStorage().getUploadDir()).toAbsolutePath().normalize();
    }

    // 把文件字节安全存到“总仓库/公司编号/文档编号.后缀”里，并返回最终文件路径
    public String save(UUID workspaceId, UUID documentId, String extension, byte[] bytes) throws IOException {
        // 拼出这家公司专属的子文件夹路径并消除“..”等花招
        Path tenantDir = baseDir.resolve(workspaceId.toString()).normalize();
        // 安全防线：确保公司文件夹绝对跑不出总仓库根目录外面
        if (!tenantDir.startsWith(baseDir)) {
            // 发现疑似路径穿越攻击，立刻拉警报拒绝
            throw new SecurityException("Invalid workspace storage path");
        }
        // 如果这家公司的文件夹还不存在，就自动帮它建好
        Files.createDirectories(tenantDir);
        // 把后缀里除了字母和数字以外的怪字符全删掉，防止文件名注入
        String safeExt = extension.replaceAll("[^a-zA-Z0-9]", "");
        // 拼出最终文件保存路径（用文档 UUID 当文件名，绝不重名也防乱码）
        Path target = tenantDir.resolve(documentId + "." + safeExt).normalize();
        // 第二道安全防线：确认最终文件路径稳稳落在自家公司文件夹里面
        if (!target.startsWith(tenantDir)) {
            // 发现越界路径，立刻报错拦截
            throw new SecurityException("Invalid document storage path");
        }
        // 把文件的原始字节一口气写到硬盘上
        Files.write(target, bytes);
        // 返回保存好的硬盘路径字符串，方便记进数据库
        return target.toString();
    }

    // 检查硬盘上指定路径的原始文件是不是还真真切切存在（云端临时磁盘重启后可能已清空）
    public boolean exists(String storagePath) {
        // 路径为空时肯定不存在
        if (storagePath == null || storagePath.isBlank()) {
            // 返回不存在
            return false;
        }
        // 安全检查路径指向的是否是一个真实的常规文件
        try {
            // 标准化路径后判断是否可读常规文件
            Path path = Paths.get(storagePath).toAbsolutePath().normalize();
            // 返回文件是否存在
            return Files.isRegularFile(path);
        // 遇到非法路径格式时兜底返回 false
        } catch (Exception e) {
            // 路径异常按不存在处理
            return false;
        }
    }

    // 根据数据库记下的硬盘路径，把文件原始字节重新读回内存
    public byte[] load(String storagePath) throws IOException {
        // 整理路径并转成标准绝对路径
        Path path = Paths.get(storagePath).toAbsolutePath().normalize();
        // 一口气读取文件的所有字节返回
        return Files.readAllBytes(path);
    }

    // 悄悄删掉硬盘上的旧文件（就算文件本来不在或删失败也不弄崩主流程）
    public void deleteQuietly(String storagePath) {
        // 如果路径是空的，啥也不用删直接返回
        if (storagePath == null || storagePath.isBlank()) {
            // 结束清理
            return;
        }
        // 尝试从硬盘删除该文件
        try {
            // 存在就删掉，不存在也不报错
            Files.deleteIfExists(Paths.get(storagePath));
        // 万一文件被锁住删不掉，只记一条警告日志，不耽误用户操作
        } catch (Exception e) {
            // 打印删文件失败的警告信息
            log.warn("Failed to delete stored document file {}: {}", storagePath, e.getMessage());
        }
    }
}
