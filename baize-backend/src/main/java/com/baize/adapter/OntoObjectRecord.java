package com.baize.adapter;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OntoObjectRecord {
    private String instanceCode;
    private String objectTypeCode;
    private String industryDomain;
    private String title;
    private String status;
    private String severity;
    private String depotId;
    private String depotName;
    private String ownerId;
    private String sourceMode;
    private String externalRefNo;
    private Map<String, Object> properties;
    private List<String> authorizedActions;
}
