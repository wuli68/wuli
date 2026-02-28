package cn.iocoder.yudao.module.gis.service.device;

import java.util.List;
import java.util.Map;

public interface DeviceRawDataHandlerService {
    void handleBuzData(List<Map<String, Object>> dataMap);
    void handleHeartbeatData(List<Map<String, Object>> heartbeatData);
}
