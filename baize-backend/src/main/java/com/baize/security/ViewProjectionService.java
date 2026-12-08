package com.baize.security;

import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 三层动态视图投影服务：
 * 同一条本体实例，按当前登录角色动态裁剪可见字段并绑定授权操作按钮，无需老系统改造页面。
 */
@Service
public class ViewProjectionService {

    @SuppressWarnings("unchecked")
    public Map<String, Object> projectProperties(
            Map<String, Object> rawProperties,
            Map<String, Object> roleViewConfig,
            UserContext ctx) {
        if (rawProperties == null) {
            return Collections.emptyMap();
        }
        if (roleViewConfig == null || !roleViewConfig.containsKey(ctx.getRoleCode())) {
            return new LinkedHashMap<>(rawProperties);
        }
        Object roleEntry = roleViewConfig.get(ctx.getRoleCode());
        if (!(roleEntry instanceof Map<?, ?> roleMap)) {
            return new LinkedHashMap<>(rawProperties);
        }
        Object visibleObj = roleMap.get("visibleFields");
        if (!(visibleObj instanceof List<?> visibleFields) || visibleFields.isEmpty()) {
            return new LinkedHashMap<>(rawProperties);
        }
        Map<String, Object> projected = new LinkedHashMap<>();
        for (Object field : visibleFields) {
            String key = String.valueOf(field);
            if (rawProperties.containsKey(key)) {
                projected.put(key, rawProperties.get(key));
            }
        }
        return projected;
    }

    @SuppressWarnings("unchecked")
    public List<String> resolveAuthorizedActions(
            Map<String, Object> roleViewConfig,
            UserContext ctx) {
        if (roleViewConfig == null || !roleViewConfig.containsKey(ctx.getRoleCode())) {
            return Collections.emptyList();
        }
        Object roleEntry = roleViewConfig.get(ctx.getRoleCode());
        if (!(roleEntry instanceof Map<?, ?> roleMap)) {
            return Collections.emptyList();
        }
        Object actionsObj = roleMap.get("actions");
        if (!(actionsObj instanceof List<?> actionList)) {
            return Collections.emptyList();
        }
        return actionList.stream()
                .map(String::valueOf)
                .filter(act -> ctx.hasAllScope(ctx.getAllowedActions()) || ctx.getAllowedActions().contains(act))
                .toList();
    }
}
