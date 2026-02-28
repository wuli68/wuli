package com.xlingdata.plugin.diagnosis.service.parse;


import lombok.extern.slf4j.Slf4j;

import java.util.*;

@Slf4j
public class ChannelRecordNormalizer {

    /**
     * 将原始 meta 信息标准化为统一结构
     * @param raw 原始 meta 字段（来源于 TDMS / SPEEDUP）
     * @param fileType 文件类型：TDMS、SPEEDUP
     * @return 标准字段结构的 meta 信息
     *
     * 统一结构如下：
     * {
     *   "__type": "meta",
     *   "channel": "CH4",          // 通道编号或名称（统一字段）
     *   "group": "DATA",           // 通道组或来源分组
     *   "display_name": "主轴",     // 展示名称（可选）
     *   "unit": "g",               // 物理单位
     *   "source_type": "TDMS"      // 数据来源标识
     * }
     */
    public static Map<String, Object> normalizeMeta(Map<String, Object> raw, String fileType) {
        Map<String, Object> norm = new LinkedHashMap<>();
        norm.put("__type", "meta");

        if ("TDMS".equalsIgnoreCase(fileType)) {
            norm.put("channel", raw.get("channel"));  // 如 #4中子信号
            norm.put("group", raw.getOrDefault("group", ""));
            norm.put("display_name", raw.getOrDefault("display_name", ""));
            norm.put("unit", raw.getOrDefault("unit_string", ""));
            norm.put("device_name", "DEV-001");  //基于具体的数据结构临时处理
        } else {
            // SPEEDUP 格式：通道信息在 channelName, 单位在 unit
            norm.put("channel", raw.get("channelName"));      // 如 CH4
            norm.put("group", raw.getOrDefault("typeName", ""));
            norm.put("display_name", raw.getOrDefault("channelName", ""));
            norm.put("unit", raw.getOrDefault("unit", ""));
            norm.put("device_name", raw.getOrDefault("data", ""));  //基于具体的数据结构临时处理
        }

        norm.put("source_type", fileType);
        return norm;
    }

    /**
     * 将原始 data 信息标准化为统一结构
     * @param raw 原始 data 记录（来源于 TDMS / SPEEDUP）
     * @param fileType 文件类型：TDMS、SPEEDUP
     * @return 标准字段结构的 data 信息
     *
     * 统一结构如下：
     * {
     *   "__type": "data",
     *   "channel": "CH4",     // 与 meta 中 channel 对应
     *   "group": "DATA",
     *   "data": [...数值数组...]
     * }
     */
    public static Map<String, Object> normalizeData(Map<String, Object> raw, String fileType) {
        Map<String, Object> norm = new LinkedHashMap<>();
        norm.put("__type", "data");

        if ("TDMS".equalsIgnoreCase(fileType)) {
            norm.put("channel", raw.get("channel"));
            norm.put("group", raw.getOrDefault("group", ""));
        } else {
            norm.put("channel", raw.get("channelName"));
            norm.put("group", raw.getOrDefault("typeName", ""));
        }

        norm.put("data", raw.get("data"));
        return norm;
    }

    /**
     * 快速批量处理所有 meta
     */
    public static List<Map<String, Object>> normalizeMetaList(List<Map<String, Object>> rawList, String fileType) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> raw : rawList) {
            result.add(normalizeMeta(raw, fileType));
        }
        return result;
    }

    /**
     * 快速批量处理所有 data
     */
    public static List<Map<String, Object>> normalizeDataList(List<Map<String, Object>> rawList, String fileType) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> raw : rawList) {
            result.add(normalizeData(raw, fileType));
        }
        return result;
    }
}
