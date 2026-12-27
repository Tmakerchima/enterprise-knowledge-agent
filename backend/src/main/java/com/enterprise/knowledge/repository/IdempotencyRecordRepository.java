// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入防重记录实体、JPA 仓库接口以及可选值和编号工具
import com.enterprise.knowledge.domain.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

// 幂等防重记录仓库，用来查用户之前是不是已经发过一模一样的请求
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID> {
    // 按公司、用户、防重钥匙和接口路径四重核对，找找之前有没有存过结果
    Optional<IdempotencyRecord> findByWorkspaceIdAndUserIdAndIdempotencyKeyAndEndpoint(
            UUID workspaceId, UUID userId, String idempotencyKey, String endpoint
    );
}
