// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入用户实体、JPA 仓库接口以及常用集合工具
import com.enterprise.knowledge.domain.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 用户账号仓库，负责登录查邮箱、管理公司成员和统计人数
public interface UserRepository extends JpaRepository<User, UUID> {
    // 按邮箱找用户（不管大小写），登录验证时最常用到
    Optional<User> findByEmailIgnoreCase(String email);
    // 检查这个邮箱是不是已经被别人注册过了（不管大小写）
    boolean existsByEmailIgnoreCase(String email);
    // 按注册时间从早到晚列出某家公司的全部员工名单
    List<User> findByWorkspaceIdOrderByCreatedAtAsc(UUID workspaceId);
    // 超级管理员专用：按注册时间从早到晚列出全平台所有用户
    List<User> findAllByOrderByCreatedAtAsc();
    // 按用户编号和公司编号精准找人，防止越权修改别家公司员工
    Optional<User> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    // 统计某家公司名下一共有多少个账号
    long countByWorkspaceId(UUID workspaceId);
    // 统计某家公司里当前处于启用状态的在职员工人数
    long countByWorkspaceIdAndActiveTrue(UUID workspaceId);
}
