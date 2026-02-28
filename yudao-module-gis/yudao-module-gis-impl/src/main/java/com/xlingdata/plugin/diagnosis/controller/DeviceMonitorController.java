package com.xlingdata.plugin.diagnosis.controller;


import com.xlingdata.plugin.diagnosis.common.result.CommonResult;
import com.xlingdata.plugin.diagnosis.service.feature.DeviceFeatureService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/admin-api/api/device")
@Slf4j
public class DeviceMonitorController {

    @Autowired
    private DeviceFeatureService deviceFeatureService;

    @PostMapping("/feature/arrow/download")
    public @ResponseBody byte[] downloadFeatureArrow(@RequestBody Map<String, Object> request) {
        String deviceId = (String) request.get("deviceName");
        String featureName = (String) request.get("featureName");
        String startTime = (String) request.get("startTime");
        String endTime = (String) request.get("endTime");

        if (deviceId == null || featureName == null || startTime == null || endTime == null) {
            log.warn("❌ 参数缺失: deviceName={}, featureName={}, startTime={}, endTime={}",
                    deviceId, featureName, startTime, endTime);
            return new byte[0];
        }

        return deviceFeatureService.queryFeatureSeriesAsArrowByTimeRange(deviceId, featureName, startTime, endTime);
    }




    @PostMapping("/feature/query")
    public Map<String, Object> queryFeatureSeries(@RequestBody Map<String, Object> request) {
        String deviceId = (String) request.get("deviceName");
        String featureName = (String) request.get("featureName");
        String startTime = (String) request.get("startTime");
        String endTime = (String) request.get("endTime");

        if (deviceId == null || featureName == null || startTime == null || endTime == null) {
            log.warn("❌ 参数缺失: deviceName={}, featureName={}, startTime={}, endTime={}",
                    deviceId, featureName, startTime, endTime);
            return CommonResult.failure("参数不完整");
        }

        try {
            // ✅ 直接调用基于 Arrow 文件解析的时序查询方法（已自动格式化时间）
            List<Map<String, Object>> records = deviceFeatureService
                    .queryFeatureSeriesByTimeRange(deviceId, featureName, startTime, endTime);

            for (Map<String, Object> point : records) {
                point.put("feature", featureName); // 可选：添加特征名用于前端标识
            }

            Map<String, Object> data = new HashMap<>();
            data.put("records", records);
            return CommonResult.success(data);

        } catch (Exception e) {
            log.error("❌ 查询设备特征数据失败: {}, {}, {}, {}", deviceId, featureName, startTime, endTime, e);
            return CommonResult.failure("查询失败: " + e.getMessage());
        }
    }




}

