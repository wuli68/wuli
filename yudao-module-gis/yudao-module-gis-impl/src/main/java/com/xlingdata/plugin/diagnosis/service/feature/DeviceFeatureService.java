package com.xlingdata.plugin.diagnosis.service.feature;

import com.xlingdata.plugin.diagnosis.service.storage.DatabaseAdapterService;
import com.xlingdata.plugin.diagnosis.service.storage.FileStorageService;
import com.xlingdata.plugin.diagnosis.service.storage.StoreDataUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class DeviceFeatureService {

    @Autowired
    private DatabaseAdapterService databaseAdapterService;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private StoreDataUtils storeDataUtils;
    /**
     * 将设备的多个特征值记录为时序数据（按特征分组）
     */
    public void appendDeviceFeatureSeries(String deviceName, List<Map<String, Object>> features) {
        for (Map<String, Object> feature : features) {
            String featureName = (String) feature.get("feature_name");
            Object value = feature.get("value");
            String timestamp = (String) feature.get("timestamp");

            try {
                // Step 1: 加载或创建元数据（数据库 + 文件路径）
                Map<String, Object> meta = databaseAdapterService
                        .getOrCreateFeatureMeta(deviceName, featureName, timestamp);

                String pathStr =storeDataUtils.buildFeatureValueDirPath(deviceName,featureName);
                Path filePath = Paths.get(pathStr);

                // Step 2: 追加值到文件
                fileStorageService.appendFeatureValue(filePath, timestamp, value);

                // Step 3: 更新元数据（时间范围、value_count）
                updateFeatureMeta(meta, timestamp);

                databaseAdapterService.updateFeatureMeta(meta);
            } catch (Exception e) {
                log.error("❌ 追加设备特征失败：device={}, feature={}, value={}, timestamp={}",
                        deviceName, featureName, value, timestamp, e);
            }
        }
    }





    private void updateFeatureMeta(Map<String, Object> meta, String timestampStr) {
        String start = toTimestampString(meta.get("start_time"));
        String last = toTimestampString(meta.get("last_time"));

        // 更新时间边界
        if (start == null || timestampStr.compareTo(start) < 0) {
            meta.put("start_time", timestampStr);
        }
        if (last == null || timestampStr.compareTo(last) > 0) {
            meta.put("last_time", timestampStr);
        }

        // 增加 value_count 计数
        int count = meta.get("value_count") != null
                ? ((Number) meta.get("value_count")).intValue() + 1
                : 1;
        meta.put("value_count", count);
    }

    private String toTimestampString(Object obj) {
        if (obj == null) return null;

        if (obj instanceof String) {
            return (String) obj;
        } else if (obj instanceof Timestamp) {
            return ((Timestamp) obj).toLocalDateTime().toString();
        } else if (obj instanceof Date) {
            return new Timestamp(((Date) obj).getTime()).toLocalDateTime().toString();
        } else {
            throw new IllegalArgumentException("无法转换时间字段类型: " + obj.getClass());
        }
    }

    public List<Map<String, Object>> queryFeatureSeriesByTimeRange(
            String deviceName,
            String featureName,
            String startTime,
            String endTime) {

        try {
            String pathStr =storeDataUtils.buildFeatureValueDirPath(deviceName,featureName);
            Path baseDir = Paths.get(pathStr);


            // 2. 调用底层文件读取服务
            return fileStorageService.queryFeatureRange(baseDir, startTime, endTime);

        } catch (Exception e) {
            log.error("❌ 查询设备特征时序失败: {}, {}, {}, {}", deviceName, featureName, startTime, endTime, e);
            return new ArrayList<>(); // ✅ JDK 1.8 兼容写法
        }
    }


    public byte[] queryFeatureSeriesAsArrowByTimeRange(
            String deviceName,
            String featureName,
            String startTime,
            String endTime) {

        try {
            String pathStr =storeDataUtils.buildFeatureValueDirPath(deviceName,featureName);
            Path baseDir = Paths.get(pathStr);

            return fileStorageService.queryFeatureRangeAsArrow(baseDir, startTime, endTime);

        } catch (Exception e) {
            log.error("❌ 查询设备特征 Arrow 数据失败: {}, {}, {}, {}", deviceName, featureName, startTime, endTime, e);
            return new byte[0];
        }
    }



}
