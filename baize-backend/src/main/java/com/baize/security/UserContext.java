package com.baize.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 当前登录用户的组织上下文、多角色与四维有效权限快照。
 * 由 JWT 鉴权过滤器实时构建并绑定到线程上下文。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserContext {
    private String userCode;
    private String username;
    private String displayName;
    /** 主角色编码（保持向后兼容） */
    private String roleCode;
    /** 主角色名称 */
    private String roleName;
    /** 绑定的全部启用角色编码列表（支持兼岗多角色） */
    @Builder.Default
    private List<String> roleCodes = Collections.emptyList();
    /** 绑定的全部启用角色名称列表 */
    @Builder.Default
    private List<String> roleNames = Collections.emptyList();

    private String groupName;
    private String companyName;
    /** 所属部门编码（与 depotId 统一对齐） */
    private String deptCode;
    private String depotId;
    private String depotName;
    private String jobTitle;
    private String phone;
    private String email;
    private String avatarBadge;
    private boolean mustChangePassword;
    private boolean demoPreset;

    /** 可见前端菜单模块 */
    @Builder.Default
    private List<String> allowedMenus = Collections.emptyList();

    /** ① 允许访问的数据源清单 */
    @Builder.Default
    private List<String> allowedDatasources = Collections.emptyList();

    /** ② 行级 ABAC 允许访问的部门/场站范围（含下级部门自动展开与有效临时授权） */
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

    public boolean hasRole(String code) {
        if (code == null) {
            return false;
        }
        return code.equals(roleCode) || (roleCodes != null && roleCodes.contains(code));
    }
}
