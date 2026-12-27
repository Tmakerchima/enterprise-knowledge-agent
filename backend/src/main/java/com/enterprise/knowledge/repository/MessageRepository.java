// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入聊天消息实体、JPA 仓库接口以及列表和编号工具
import com.enterprise.knowledge.domain.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

// 聊天消息仓库，负责按顺序读取、统计和清理对话框里的历史聊天记录
public interface MessageRepository extends JpaRepository<Message, UUID> {
    // 按发送时间从小到大拉出某个聊天窗口的全部历史消息
    List<Message> findByWorkspaceIdAndConversationIdOrderByCreatedAtAsc(UUID workspaceId, UUID conversationId);
    // 数一数某个聊天窗口里一共聊了多少条消息
    long countByWorkspaceIdAndConversationId(UUID workspaceId, UUID conversationId);
    // 删除整个聊天窗口时，顺手把它里面的历史消息全清空
    void deleteByWorkspaceIdAndConversationId(UUID workspaceId, UUID conversationId);
}
