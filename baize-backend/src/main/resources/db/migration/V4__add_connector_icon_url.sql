-- ============================================================================
-- 「白泽」平台 Flyway V4：外部系统连接器增加自定义图标字段 icon_url
-- ============================================================================

ALTER TABLE sys_connector_config
    ADD COLUMN IF NOT EXISTS icon_url TEXT;

COMMENT ON COLUMN sys_connector_config.icon_url IS '外部系统图标（支持用户上传的图片 Data URL 或静态图标路径）';

UPDATE sys_connector_config
SET icon_url = '/connector-icons/oa.svg'
WHERE connector_code = 'CONN_OA_LEAVE' AND (icon_url IS NULL OR icon_url = '');

UPDATE sys_connector_config
SET icon_url = '/connector-icons/hr.svg'
WHERE connector_code = 'CONN_HR_ATTENDANCE' AND (icon_url IS NULL OR icon_url = '');

UPDATE sys_connector_config
SET icon_url = '/connector-icons/bus-dispatch.svg'
WHERE connector_code = 'CONN_BUS_DISPATCH' AND (icon_url IS NULL OR icon_url = '');

UPDATE sys_connector_config
SET icon_url = '/connector-icons/eam.svg'
WHERE connector_code = 'CONN_MAINT_EAM' AND (icon_url IS NULL OR icon_url = '');

UPDATE sys_connector_config
SET icon_url = '/connector-icons/scada.svg'
WHERE connector_code = 'CONN_WATER_SCADA' AND (icon_url IS NULL OR icon_url = '');
