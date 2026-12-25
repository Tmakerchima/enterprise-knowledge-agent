package com.enterprise.knowledge.document;

import com.enterprise.knowledge.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Service
public class DocumentStorageService {

    private static final Logger log = LoggerFactory.getLogger(DocumentStorageService.class);
    private final Path baseDir;

    public DocumentStorageService(AppProperties appProperties) {
        this.baseDir = Paths.get(appProperties.getStorage().getUploadDir()).toAbsolutePath().normalize();
    }

    public String save(UUID workspaceId, UUID documentId, String extension, byte[] bytes) throws IOException {
        Path tenantDir = baseDir.resolve(workspaceId.toString()).normalize();
        if (!tenantDir.startsWith(baseDir)) {
            throw new SecurityException("Invalid workspace storage path");
        }
        Files.createDirectories(tenantDir);
        String safeExt = extension.replaceAll("[^a-zA-Z0-9]", "");
        Path target = tenantDir.resolve(documentId + "." + safeExt).normalize();
        if (!target.startsWith(tenantDir)) {
            throw new SecurityException("Invalid document storage path");
        }
        Files.write(target, bytes);
        return target.toString();
    }

    public byte[] load(String storagePath) throws IOException {
        Path path = Paths.get(storagePath).toAbsolutePath().normalize();
        return Files.readAllBytes(path);
    }

    public void deleteQuietly(String storagePath) {
        if (storagePath == null || storagePath.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(Paths.get(storagePath));
        } catch (Exception e) {
            log.warn("Failed to delete stored document file {}: {}", storagePath, e.getMessage());
        }
    }
}
