-- 演示接口仅用于展示配置，域名不指向真实业务系统。
INSERT INTO sys_connector_config (
    connector_code, connector_name, system_category, access_mode, base_url,
    query_endpoint, bound_object_type, field_mappings, description, icon_url
) VALUES
(
    'CONN_QZ_PARK', '泉州发展集团·园区设备管理系统', 'CUSTOM', 'READ_ONLY',
    'https://park.qz.example.invalid/api/v1', 'GET /devices/{assetCode}', 'Asset',
    '[
        {"externalField":"device_code","ontoField":"assetCode","label":"园区设备编号","transform":"direct"},
        {"externalField":"device_status","ontoField":"runStatus","label":"园区设备状态","transform":"enum_map"}
    ]'::jsonb,
    '演示接口，按编号查询园区设备的当前状态。', '/connector-icons/qz-park.jpg'
),
(
    'CONN_QZ_SITE', '泉州城建集团·智慧工地监管系统', 'CUSTOM', 'READ_ONLY',
    'https://site.qz.example.invalid/api/v1', 'GET /machines/{assetCode}', 'Asset',
    '[
        {"externalField":"machine_code","ontoField":"assetCode","label":"施工机械编号","transform":"direct"},
        {"externalField":"machine_status","ontoField":"runStatus","label":"施工机械状态","transform":"enum_map"}
    ]'::jsonb,
    '演示接口，按编号查询施工机械的当前状态。', '/connector-icons/qz-site.jpg'
),
(
    'CONN_QZ_TOUR', '泉州文旅集团·景区票务运维系统', 'CUSTOM', 'READ_ONLY',
    'https://tour.qz.example.invalid/api/v1', 'GET /gates/{assetCode}', 'Asset',
    '[
        {"externalField":"gate_code","ontoField":"assetCode","label":"检票闸机编号","transform":"direct"},
        {"externalField":"gate_status","ontoField":"runStatus","label":"检票闸机状态","transform":"enum_map"}
    ]'::jsonb,
    '演示接口，按编号查询检票闸机的当前状态。', '/connector-icons/qz-tour.jpg'
),
(
    'CONN_QZ_FLEET', '泉州发展集团·车队调度系统', 'DISPATCH', 'READ_ONLY',
    'https://fleet.qz.example.invalid/api/v1', 'GET /vehicles/{assetCode}', 'Asset',
    '[
        {"externalField":"vehicle_code","ontoField":"assetCode","label":"运营车辆编号","transform":"direct"},
        {"externalField":"vehicle_status","ontoField":"runStatus","label":"运营车辆状态","transform":"enum_map"}
    ]'::jsonb,
    '演示接口，按编号查询运营车辆的当前状态。', '/connector-icons/qz-fleet.jpg'
),
(
    'CONN_QZ_ASSETS', '泉州国资·经营性资产监管系统', 'CUSTOM', 'READ_ONLY',
    'https://assets.qz.example.invalid/api/v1', 'GET /assets/{assetCode}', 'Asset',
    '[
        {"externalField":"asset_code","ontoField":"assetCode","label":"经营性资产编号","transform":"direct"},
        {"externalField":"asset_status","ontoField":"runStatus","label":"经营性资产状态","transform":"enum_map"}
    ]'::jsonb,
    '演示接口，按编号查询经营性资产的当前状态。', '/connector-icons/qz-assets.jpg'
)
ON CONFLICT (connector_code) DO NOTHING;
