package com.baize.security;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 三层动态视图投影服务：
 * 同一条本体实例，按当前登录用户所绑定的系统角色动态裁剪可见字段并绑定授权操作按钮，无需老系统改造页面。
 */
@Service
public class ViewProjectionService {

    public Map<String, Object> projectProperties(
            Map<String, Object> rawProperties,
            Map<String, Object> roleViewConfig,
            UserContext ctx) {
        if (rawProperties == null) {
            return Collections.emptyMap();
        }
        if (roleViewConfig == null || roleViewConfig.isEmpty()) {
            return new LinkedHashMap<>(rawProperties);
        }
        List<String> matchedRoleCodes = resolveMatchedRoles(roleViewConfig, ctx);
        if (matchedRoleCodes.isEmpty()) {
            return new LinkedHashMap<>(rawProperties);
        }
        Set<String> unionVisibleFields = new LinkedHashSet<>();
        boolean anyUnrestricted = false;
        for (String roleCode : matchedRoleCodes) {
            Object roleEntry = roleViewConfig.get(roleCode);
            if (!(roleEntry instanceof Map<?, ?> roleMap)) {
                anyUnrestricted = true;
                continue;
            }
            Object visibleObj = roleMap.get("visibleFields");
            if (!(visibleObj instanceof List<?> visibleFields) || visibleFields.isEmpty()) {
                anyUnrestricted = true;
                continue;
            }
            for (Object field : visibleFields) {
                unionVisibleFields.add(String.valueOf(field));
            }
        }
        if (anyUnrestricted || unionVisibleFields.isEmpty()) {
            return new LinkedHashMap<>(rawProperties);
        }
        Map<String, Object> projected = new LinkedHashMap<>();
        for (String key : unionVisibleFields) {
            if (rawProperties.containsKey(key)) {
                projected.put(key, rawProperties.get(key));
            }
        }
        return projected;
    }

    public List<String> resolveAuthorizedActions(
            Map<String, Object> roleViewConfig,
            UserContext ctx) {
        if (roleViewConfig == null || roleViewConfig.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> matchedRoleCodes = resolveMatchedRoles(roleViewConfig, ctx);
        if (matchedRoleCodes.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> mergedActions = new LinkedHashSet<>();
        for (String roleCode : matchedRoleCodes) {
            Object roleEntry = roleViewConfig.get(roleCode);
            if (!(roleEntry instanceof Map<?, ?> roleMap)) {
                continue;
            }
            Object actionsObj = roleMap.get("actions");
            if (!(actionsObj instanceof List<?> actionList)) {
                continue;
            }
            for (Object act : actionList) {
                String code = String.valueOf(act);
                if (ctx.hasAllScope(ctx.getAllowedActions()) || ctx.getAllowedActions().contains(code)) {
                    mergedActions.add(code);
                }
            }
        }
        return new ArrayList<>(mergedActions);
    }

    private List<String> resolveMatchedRoles(Map<String, Object> roleViewConfig, UserContext ctx) {
        Set<String> candidates = new LinkedHashSet<>();
        if (ctx.getRoleCode() != null && !ctx.getRoleCode().isBlank()) {
            candidates.add(ctx.getRoleCode());
        }
        if (ctx.getRoleCodes() != null) {
            for (String rc : ctx.getRoleCodes()) {
                if (rc != null && !rc.isBlank()) {
                    candidates.add(rc);
                }
            }
        }
        List<String> matched = new ArrayList<>();
        for (String rc : candidates) {
            if (roleViewConfig.containsKey(rc)) {
                matched.add(rc);
            }
        }
        return matched;
    }
}
