// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入聊天会话实体、JPA 仓库接口以及常用集合工具
import com.enterprise.knowledge.domain.entity.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 聊天会话仓库，专门管理用户的每一个对话窗口记录
public interface ConversationRepository extends JpaRepository<Conversation, UUID> {
    // 查出本公司某位用户的所有聊天窗口，最近聊过的排在最上面
    List<Conversation> findByWorkspaceIdAndUserIdOrderByUpdatedAtDesc(UUID workspaceId, UUID userId);
    // 查出本公司里所有人的聊天窗口，按最后活跃时间倒序排
    List<Conversation> findByWorkspaceIdOrderByUpdatedAtDesc(UUID workspaceId);
    // 核对会话号、公司号和用户号，确保只能打开自己的聊天窗口
    Optional<Conversation> findByIdAndWorkspaceIdAndUserId(UUID id, UUID workspaceId, UUID userId);
    // 管理员按会话号和公司号查找本公司内的某个聊天窗口
    Optional<Conversation> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    // 统计某家公司一共开启过多少个聊天窗口
    long countByWorkspaceId(UUID workspaceId);
}
