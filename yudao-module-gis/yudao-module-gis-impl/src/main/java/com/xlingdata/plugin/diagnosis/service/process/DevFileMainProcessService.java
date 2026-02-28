package com.xlingdata.plugin.diagnosis.service.process;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import com.alibaba.fastjson.JSON;
import com.xlingdata.plugin.diagnosis.service.feature.DeviceFeatureService;
import com.xlingdata.plugin.diagnosis.service.parse.ArrowEncoder;
import com.xlingdata.plugin.diagnosis.service.parse.ParquetFetchHandler;
import com.xlingdata.plugin.diagnosis.service.python.PythonFeatureClient;
import com.xlingdata.plugin.diagnosis.service.realtimemonitor.DiagnosisWebSocketSender;
import com.xlingdata.plugin.diagnosis.service.storage.DatabaseAdapterService;
import com.xlingdata.plugin.diagnosis.service.storage.FileStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class DevFileMainProcessService {

    @Autowired
    private TenantSysConfigService tenantSystemConfigService;

    @Autowired
    private OnlineCodeService onlineCodeService;


    @Autowired
    private ParquetFetchHandler parquetFetchHandler;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private   PythonFeatureClient pythonFeatureClient;

    @Autowired
    private ArrowEncoder arrowEncoder;
    @Autowired
    private DeviceFeatureService deviceFeatureService;

    @Autowired
    private DatabaseAdapterService databaseAdapterService;

    // 外部业务调用统一入口（含解析与后处理、入库等，供其他Service或定时任务调用）


    public void processFileAndPersist(Path filePath) {
        log.info("🔍【开始处理】解析并保存设备数据文件: {}", filePath.getFileName());

        try {
            // Step 1: 读取并解析文件配置
            Map<String, Object> parseConfig = resolveConfig(filePath);
            log.debug("✅ [Step 1] 解析配置加载成功: {}", parseConfig);

            // Step 2: 解析文件为结构化数据
            List<Map<String, Object>> dataSets = parseBinaryFile(filePath, parseConfig);
            if (dataSets == null || dataSets.isEmpty()) {
                log.warn("⚠️ [Step 2] 文件解析结果为空，跳过: {}", filePath.getFileName());
                return;
            }
            log.info("✅ [Step 2] 文件解析成功，记录数: {}", dataSets.size());

            // Step 3: 保存 Arrow 文件 + 获取元信息
            String devFileType = String.valueOf(parseConfig.get("dev_file_type"));
            Map<String, Object> parsedResult = fileStorageService.parsedAndSaveArrowFile(filePath, dataSets, devFileType);

            @SuppressWarnings("unchecked")
            Map<String, Object> rawRecord = (Map<String, Object>) parsedResult.get("rawRecord");

            // Step 4: 保存原始数据记录
            Long recordId = databaseAdapterService.saveDevRawRecord(rawRecord);
            rawRecord.put("id", recordId);
            log.info("✅ [Step 4] 原始记录保存成功: device_id={}, record_id={}", rawRecord.get("device_id"), recordId);

            // Step 5: 提取设备名称 & 通道元信息
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> channelMeta = (List<Map<String, Object>>) parsedResult.get("channelMeta");
            String deviceName = String.valueOf(rawRecord.get("device_name"));

            // Step 6: 调用 Python 提取特征值
            List<Map<String, Object>> channelFeatures = extractFeaturesByPython(deviceName, dataSets, channelMeta);
            log.info("✅ [Step 6] 特征提取成功，通道数: {}", channelFeatures.size());
            channelFeatures = channelFeatures.stream()
                    .filter(feature -> feature.get("value") != null)
                    .collect(Collectors.toList());

            log.info("✅ [Step 6] 特征提取成功，通道数: {}", channelFeatures.size());

           // Step 7: 构建特征摘要，仅保留 feature_name 和 value 字段
            List<Map<String, Object>> featureSnapshot = channelFeatures.stream()
                    .map(feature -> {
                        Map<String, Object> simple = new HashMap<>();
                        simple.put("feature_name", feature.get("feature_name"));
                        simple.put("value", feature.get("value"));
                        simple.put("timestamp", feature.get("timestamp"));
                        return simple;
                    })
                    .collect(Collectors.toList());

            rawRecord.put("feature_count", featureSnapshot.size());
            rawRecord.put("feature_snapshot", JSON.toJSONString(featureSnapshot));

            databaseAdapterService.updateDevRawRecord(rawRecord);
            log.info("✅ [Step 7] 实时数据表特征字段更新完成");

            // 🔄 Step 7.5: 实时推送特征数据
            DiagnosisWebSocketSender.pushFeatureData(deviceName, channelFeatures);
            log.info("✅ 实时特征数据推送完成");

            // Step 8: 持久化特征值至 Arrow 文件（设备维度）
            deviceFeatureService.appendDeviceFeatureSeries(deviceName, channelFeatures);
            log.info("✅ [Step 8] 特征值已追加写入 Arrow 文件");

            // Step 9: 状态评估与诊断逻辑（异常隔离）
            try {
                Map<String, Object> state = pythonFeatureClient.evaluateDeviceState(deviceName, channelFeatures);
                String label = (String) state.get("label");  // 提取中文名

                log.info("📊 [Step 9-1] 状态评估完成: device={}, state={}", deviceName, state);

                if ("高报".equals(label) || "低报".equals(label)) {
                    Map<String, Object> diagnosis = pythonFeatureClient.diagnoseFault(deviceName, channelFeatures);
                    log.info("🔍 [Step 9-2] 故障诊断结果: {}", diagnosis);
                    // 持久化诊断结果
                    databaseAdapterService.saveDiagnosisResult(deviceName, label, diagnosis);
                    log.info("✅ [Step 9-3] 故障诊断结果已保存");
                    // 推送实时数据
                    DiagnosisWebSocketSender.pushFaultState(deviceName, diagnosis);
                } else {
                    log.info("✅ [Step 9-2] 状态正常，无需诊断");
                }

            } catch (Exception e) {
                log.error("❌ [Step 9] 状态评估/故障诊断失败: device={}, error={}", deviceName, e.getMessage(), e);
            }

            log.info("🎉【完成处理】设备数据文件处理完成: {}", filePath.getFileName());

        } catch (Exception e) {
            log.error("❌【异常终止】处理文件失败: {}, 错误信息: {}", filePath, e.getMessage(), e);
        }
    }


    private List<Map<String, Object>> extractFeaturesByPython(
            String deviceName,
            List<Map<String, Object>> dataSets,
            List<Map<String, Object>> channelMeta) {

        // Step 1: 加载测点配置（Map<channelId, meta>)
        Map<String, Map<String, Object>> pointMetaMap = databaseAdapterService.loadPointMetaMap(deviceName, channelMeta);

        // Step 2: 按通道分组原始数据（Map<channelId, List<record>>）
        Map<String, List<Map<String, Object>>> channelDataMap = new HashMap<>();
        for (Map<String, Object> record : dataSets) {
            if (!"data".equals(record.get("__type"))) continue;

            String channelId =  record.get("channel").toString();
            if (channelId == null) continue;

            channelDataMap.computeIfAbsent(channelId, k -> new ArrayList<>()).add(record);
        }

        List<Map<String, Object>> featureList = databaseAdapterService.listFeatureItemsByDeviceName(deviceName);
        // Step 3: 将 channelDataMap 编码为二进制（Parquet/Arrow）
        Map<String, byte[]> channelBinaryMap = arrowEncoder.encodeChannelData(channelDataMap);

        // Step 4: 一次性调用 Python 服务进行特征提取
        return pythonFeatureClient.computeFeaturesMultipartBinary(channelBinaryMap, pointMetaMap,featureList);
    }



    private Map<String, Object> resolveConfig(Path filePath) {
        Map<String, Object> config = resolveDevFileConfig(filePath.getFileName().toString());
        if (config == null) {
            throw new RuntimeException("未找到匹配的文件类型: " + filePath.getFileName());
        }
        return config;
    }

    private List<Map<String, Object>> parseBinaryFile(Path filePath, Map<String, Object> config) throws Exception {
        List<Map<String, Object>> dataSets = parquetFetchHandler.fetchByFileName(filePath, config);
        if (dataSets == null || dataSets.isEmpty()) {
            log.warn("解析结果为空，跳过处理: {}", filePath.getFileName());
            return null;
        }
        return dataSets;
    }


    /**
     * 根据文件名，从 file_parse_version_config 表中匹配出协议版本
     */
    public Map<String, Object> resolveDevFileConfig(String filePath) {
        String tableName = tenantSystemConfigService.getConfigTableByName(
                TenantSysConfigContents.DIAGNOSIS_FILE_PARSE_VERSION_CONFIG);
        if (tableName == null) {
            log.warn("未配置文件解析协议版本表");
            return null;
        }

        OnlineQueryReqVO queryReq = new OnlineQueryReqVO();
        queryReq.setTableName(tableName);
        queryReq.setFormId(BuildSqlUtils.getFormId(tableName));

        JSONObject param = JSONUtil.createObj();
        param.set("enable", true); // 启用过滤
        queryReq.setQueryParamVOs(param.toString());

        List<Map<String, Object>> configList = onlineCodeService.queryListNoFormat(queryReq);
        String filePathLower = filePath.toLowerCase();

        for (Map<String, Object> config : configList) {
            String pattern = Objects.toString(config.get("pattern"), "").toLowerCase();
            String matchTypeStr = Objects.toString(config.get("match_type"), "");

            try {
                int matchType = Integer.parseInt(matchTypeStr);
                boolean matched = false;

                switch (matchType) {
                    case 1: // 前缀匹配
                        matched = filePathLower.startsWith(pattern);
                        break;
                    case 2: // 后缀匹配
                        matched = filePathLower.endsWith(pattern);
                        break;
                    case 3: // 正则匹配
                        matched = filePathLower.matches(pattern);
                        break;
                    default:
                        matched = false;
                }

                if (matched) {
                    return config;
                }

            } catch (Exception e) {
                log.warn("匹配判断失败: match_type={}, pattern={}", matchTypeStr, pattern, e);
            }
        }

        return null;
    }

}
