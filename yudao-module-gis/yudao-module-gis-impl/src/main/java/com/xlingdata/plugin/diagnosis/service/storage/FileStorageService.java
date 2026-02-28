package com.xlingdata.plugin.diagnosis.service.storage;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public interface FileStorageService {

    /**
     * 处理解析的数据，完成二进制文件存储及MySQL存储。
     * @param originalFilePath 原始文件路径
     * @param dataSets 已解析的数据集（含元数据）
     */
    Map<String, Object> parsedAndSaveArrowFile(Path originalFilePath, List<Map<String, Object>> dataSets, String devFileType);

    /**
     * 保存单个通道的特征值二进制文件
     */
    void appendFeatureValue(Path filePath, String timestamp, Object value);

     List<Map<String, Object>> queryFeatureRange(Path baseDir, String startTimeStr, String endTimeStr);


    byte[] queryFeatureRangeAsArrow(Path baseDir, String startTimeStr, String endTimeStr);
     /**
     * 将特征值以二进制形式写入指定路径
     * 路径格式：/data/features/{deviceId}/{featureType}/{year}.bin
     */
    void appendFeatureFileByPath(String deviceId, String featureType, String year, List<Map<String, Object>> features);

}
