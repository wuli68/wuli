package com.xlingdata.plugin.diagnosis.service.storage;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public interface DatabaseAdapterService {


    /**
     * 加载指定设备下的通道测点配置（测点管理表），用于特征提取等用途
     * @param deviceId     设备编号
     * @param channelMeta  通道信息（包含 channel 字段）
     * @return Map<channelId, 测点配置Map>
     */
    Map<String, Map<String, Object>> loadPointMetaMap(String deviceId, List<Map<String, Object>> channelMeta);


    Long saveDevRawRecord(Map<String, Object> rawRecordMap);

    void updateDevRawRecord(Map<String, Object> updatedData);

    /**
     * 通道特征值入库
     */
    /**
     * 获取或创建设备特征的元数据记录（如 device_name + feature_name）
     */
    Map<String, Object> getOrCreateFeatureMeta(String deviceName, String featureName, String timestamp);

    /**
     * 更新特征元数据（时间范围、数量、文件路径）
     */
    void updateFeatureMeta(Map<String, Object> updatedMeta);

    /**
     * 根据设备名称和特征名称获取特征元信息（文件路径、时间范围、计数等）
     */
    Map<String, Object> getFeatureMeta(String deviceName, String featureName);

    /**
     * 保存故障诊断结果
     */
    void saveDiagnosisResult(String deviceName, String currentState, Map<String, Object> result);

    /**
     * 根据设备名称查询该设备的所有特征项数据（含特征名称、时间范围、路径等）
     * 可用于特征选择下拉框、趋势图展示等用途。
     * @param deviceName 设备名称
     * @return 特征数据列表，每个 Map 表示一个特征项的记录
     */
    List<Map<String, Object>> listFeatureItemsByDeviceName(String deviceName);
}
