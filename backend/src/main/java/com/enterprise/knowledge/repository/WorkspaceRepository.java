// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入公司工作空间实体、JPA 仓库接口以及可选值和编号工具
import com.enterprise.knowledge.domain.entity.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

// 公司工作空间仓库，负责按英文短代号查找或校验公司空间
public interface WorkspaceRepository extends JpaRepository<Workspace, UUID> {
    // 通过唯一的英文短代号（slug）查出对应的公司空间
    Optional<Workspace> findBySlug(String slug);
    // 检查某个英文短代号是不是已经被别的公司抢注了
    boolean existsBySlug(String slug);
}
