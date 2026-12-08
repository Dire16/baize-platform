package com.baize.adapter;

import com.baize.security.UserContext;

import java.util.List;
import java.util.Map;

/**
 * 双模数据适配层统一接口（有老系统连 API / 无数字化基层用内置轻托管）。
 */
public interface DataSourceAdapter {

    String adapterMode();

    List<OntoObjectRecord> query(String objectType, Map<String, Object> filters, UserContext ctx);

    Map<String, Object> executeWrite(String actionCode, Map<String, Object> formData, UserContext ctx);
}
