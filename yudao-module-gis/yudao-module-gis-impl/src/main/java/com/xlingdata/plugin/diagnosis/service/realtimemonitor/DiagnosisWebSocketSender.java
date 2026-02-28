package com.xlingdata.plugin.diagnosis.service.realtimemonitor;


import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.util.*;

@Slf4j
public class DiagnosisWebSocketSender {

    /** 缓存最近一次特征数据和故障状态 */
    private static Map<String, Object> latestFeatureData;
    private static Map<String, Object> latestFaultState;
    /**
     * 推送原始特征数据（直接使用传入的 featureList）
     */
    public static void pushFeatureData(String deviceId, List<Map<String, Object>> featureList) {
        if (deviceId == null || featureList == null) {
            log.warn("⚠️ 推送特征数据缺失：deviceId 或 featureList 为 null");
            return;
        }

        Map<String, Object> result = new HashMap<>();
        result.put("type", "FEATURE_DATA");
        result.put("device_name", deviceId);
        result.put("features", featureList);
        result.put("send_time", Instant.now().toString()); // 添加当前时间戳

        // 缓存最新特征数据
        latestFeatureData = result;
        DiagnosisWebSocketServer.broadcast(result);
        log.info("📡 推送特征数据: {}", result);
    }

    /**
     * 推送故障诊断状态（直接使用传入的 faultDiagnosis）
     */
    public static void pushFaultState(String deviceId, Map<String, Object> faultDiagnosis) {
        if (deviceId == null || faultDiagnosis == null || faultDiagnosis.isEmpty()) {
            log.warn("⚠️ 推送故障状态缺失：deviceId 或 faultDiagnosis 为 null/空");
            return;
        }

        Map<String, Object> result = new HashMap<>();
        result.put("type", "FAULT_STATE");
        faultDiagnosis.put("device_name", deviceId);
        result.put("fault_state", faultDiagnosis);
        // 缓存最新故障状态
        latestFaultState = result;
        DiagnosisWebSocketServer.broadcast(result);
        log.info("📡 推送故障状态: {}", result);
    }

    public static Map<String, Object> getLatestFeatureData() {
        return latestFeatureData;
    }

    public static Map<String, Object> getLatestFaultState() {
        return latestFaultState;
    }

}
