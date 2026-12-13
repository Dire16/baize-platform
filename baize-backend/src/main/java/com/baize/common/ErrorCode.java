package com.baize.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录后再访问"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "账号或密码错误"),
    ACCOUNT_DISABLED(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "该账号已被禁用，请联系管理员"),
    ACCOUNT_LOCKED(HttpStatus.LOCKED, "ACCOUNT_LOCKED", "密码连续错误次数过多，账号已临时锁定"),
    DEMO_SWITCH_DISABLED(HttpStatus.FORBIDDEN, "DEMO_SWITCH_DISABLED", "当前环境已关闭演示模式免密切换，请使用账号密码登录"),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "未找到指定账号"),
    PERM_DATASOURCE_DENIED(HttpStatus.FORBIDDEN, "PERM_DATASOURCE_DENIED", "四维权限拦截[①数据源]：当前岗位无权访问该数据源"),
    PERM_DEPOT_DENIED(HttpStatus.FORBIDDEN, "PERM_DEPOT_DENIED", "四维权限拦截[②场站ABAC]：禁止跨场站或越权查询非管辖域台账数据"),
    KB_BUSINESS_AUTH_DENIED(HttpStatus.FORBIDDEN, "KB_BUSINESS_AUTH_DENIED", "四维权限拦截[③知识库KB-ACL]：当前岗位未获该业务分类知识库授权"),
    PERM_ACTION_DENIED(HttpStatus.FORBIDDEN, "PERM_ACTION_DENIED", "四维权限拦截[④Action二次鉴权]：当前岗位无权执行该写回操作"),
    PERM_SOD_VIOLATION(HttpStatus.FORBIDDEN, "PERM_SOD_VIOLATION", "四维权限拦截[④职责分离SoD]：监管角色严禁越级创建或篡改一线业务工单"),
    PERM_MENU_DENIED(HttpStatus.FORBIDDEN, "PERM_MENU_DENIED", "四维权限拦截：当前岗位无权访问该治理模块"),
    RULE_VIOLATION(HttpStatus.UNPROCESSABLE_ENTITY, "RULE_VIOLATION", "触发强制规章 RULES 红线拦截"),
    CONFLICT(HttpStatus.CONFLICT, "CONFLICT", "资源编码已存在或存在关联依赖冲突"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "NOT_FOUND", "未找到目标业务对象或配置"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "请求参数不合法"),
    MODEL_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "MODEL_UNAVAILABLE", "模型服务暂时不可用"),
    CONNECTOR_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "CONNECTOR_UNAVAILABLE", "外部系统暂不可用"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "系统内部异常");

    private final HttpStatus httpStatus;
    private final String code;
    private final String defaultMessage;

    ErrorCode(HttpStatus httpStatus, String code, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.defaultMessage = defaultMessage;
    }
}
