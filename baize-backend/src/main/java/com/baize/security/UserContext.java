package com.baize.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 当前登录用户的组织上下文与四维权限快照。
 * 由 JWT 鉴权过滤器构建并绑定到线程上下文。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserContext {
    private String userCode;
    private String displayName;
    private String roleCode;
    private String roleName;
    private String groupName;
    private String companyName;
    private String depotId;
    private String depotName;
    private String jobTitle;
    private String avatarBadge;

    /** 可见前端菜单模块 */
    @Builder.Default
    private List<String> allowedMenus = Collections.emptyList();

    /** ① 允许访问的数据源清单 */
    @Builder.Default
    private List<String> allowedDatasources = Collections.emptyList();

    /** ② 行级 ABAC 允许访问的场站/单位范围 */
    @Builder.Default
    private List<String> allowedDepotIds = Collections.emptyList();

    /** 行级范围模式：DEPOT / OWNER_ONLY / GROUP_READONLY / ALL */
    private String rowScopeMode;

    /** ③ 业务分类知识库 KB-ACL 授权清单 */
    @Builder.Default
    private List<String> allowedKbIds = Collections.emptyList();

    /** ④ Action 写回操作权清单 */
    @Builder.Default
    private List<String> allowedActions = Collections.emptyList();

    /** 职责分离（SoD）：监管角色只读不可修改一线工单 */
    private boolean sodReadonly;

    public boolean hasAllScope(List<String> list) {
        return list != null && list.contains("ALL");
    }
}
