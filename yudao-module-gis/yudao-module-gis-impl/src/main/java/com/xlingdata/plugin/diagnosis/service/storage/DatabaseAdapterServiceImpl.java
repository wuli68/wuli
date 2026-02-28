package com.xlingdata.plugin.diagnosis.service.storage;

import cn.iocoder.yudao.framework.dict.core.dto.DictDataRespDTO;
import cn.iocoder.yudao.framework.dict.core.util.DictFrameworkUtils;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.AssociationFormFieldVo;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

import static com.xlingdata.plugin.diagnosis.common.contant.DiagnosisConfig.DIAGNOSIS_SYS_ROOT_CONFIG;
import static com.xlingdata.plugin.diagnosis.common.contant.DiagnosisConfig.PROCESS_DATA_DIR_CONFIG;

@Slf4j
@Service
public class DatabaseAdapterServiceImpl implements DatabaseAdapterService {

    @Autowired
    private TenantSysConfigService tenantSysConfigService;

    @Autowired
    private OnlineCodeService onlineCodeService;





    @Autowired
    private  StoreDataUtils storeDataUtils;
    /**
     * 加载设备下每个通道的测点配置（来自测点管理表 online_table_36）
     */

    @Override
    public Map<String, Map<String, Object>> loadPointMetaMap(String deviceId, List<Map<String, Object>> channelMeta) {
        String tableName = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DIAGNOSIS_POINT_CONFIG);
        if (tableName == null) {
            log.warn("❌ 未配置测点管理表 DIAGNOSIS_POINT_CONFIG");
            return new HashMap<>();
        }

        Set<String> channelCodes = channelMeta.stream()
                .map(m -> Objects.toString(m.get("channel"), "").trim())
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());

        if (channelCodes.isEmpty()) {
            log.warn("⚠️ 无有效通道编号，跳过查询");
            return new HashMap<>();
        }

        JSONObject params = new JSONObject();
        params.put("equipment_id", deviceId);

        JSONObject channelQueryObj = new JSONObject();
        channelQueryObj.put("key", "measurement_code");
        channelQueryObj.put("queryType", 7); // IN 查询
        channelQueryObj.put("value", new ArrayList<>(channelCodes));

        JSONArray queryParamArray = new JSONArray();
        queryParamArray.add(channelQueryObj);

        OnlineQueryReqVO queryReq = new OnlineQueryReqVO();
        queryReq.setTableName(tableName);
        queryReq.setQueryParamVOs(queryParamArray.toJSONString());

        // ✅ 定义允许的字段集合
        Set<String> allowedKeys = Collections.unmodifiableSet(
                new HashSet<>(Arrays.asList(
                        "equipment_id", "equipment_code", "measurement_code",
                        "point_name", "point_alias", "data_type", "unit"
                ))
        );

        Map<String, Map<String, Object>> result = new HashMap<>();
        try {
            List<Map<String, Object>> configs = onlineCodeService.queryList(queryReq);
            for (Map<String, Object> conf : configs) {
                String code = Objects.toString(conf.get("measurement_code"), "").trim();
                if (!code.isEmpty()) {
                    // ✅ 保留业务字段
                    Map<String, Object> filtered = new HashMap<>();
                    for (String key : allowedKeys) {
                        if (conf.containsKey(key)) {
                            filtered.put(key, conf.get(key));
                        }
                    }
                    result.put(code, filtered);
                }
            }
        } catch (Exception e) {
            log.error("查询测点配置失败: deviceId={}, channelSet={}", deviceId, channelCodes, e);
        }

        return result;
    }






    private Integer parseIntSafe(Object obj) {
        try {
            return obj != null ? Integer.parseInt(obj.toString()) : null;
        } catch (Exception e) {
            return null;
        }
    }


    @Override
    public Long saveDevRawRecord(Map<String, Object> rawRecordMap){
        String dataTableName = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DIAGNOSIS_DEV_RAW_RECORD);
        try {
           Long recordId= onlineCodeService.insertData(dataTableName, rawRecordMap);
           return  recordId;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 更新设备原始数据记录（如更新特征值数量、快照等字段）
     */
    @Override
    public void updateDevRawRecord(Map<String, Object> updatedData) {
        String tableName = tenantSysConfigService.getConfigTableByName(
                TenantSysConfigContents.DIAGNOSIS_DEV_RAW_RECORD);
        if (tableName == null) {
            log.warn("未配置设备原始数据表，跳过更新");
            return;
        }

        try {
            // deleteSubData = false 表示不删除子表数据
            onlineCodeService.updateData(tableName, updatedData, false);
        } catch (Exception e) {
            log.error("更新设备原始数据记录失败: {}", updatedData, e);
            throw new RuntimeException("更新设备原始数据记录失败", e);
        }
    }


    @Override
    public Map<String, Object> getOrCreateFeatureMeta(String deviceName, String featureName, String timestamp) {
        String tableName = tenantSysConfigService.getConfigTableByName(
                TenantSysConfigContents.DIAGNOSIS_DEV_FEATURE_RECORD);
        if (tableName == null) {
            log.warn("❌ 未配置 DIAGNOSIS_DEV_FEATURE_META 表，跳过处理");
            return new HashMap<>();
        }

        JSONObject queryObj = new JSONObject();
        queryObj.put("device_name", deviceName);
        queryObj.put("feature_name", featureName);

        JSONArray queryParamArray = new JSONArray();
        for (Map.Entry<String, Object> entry : queryObj.entrySet()) {
            JSONObject obj = new JSONObject();
            obj.put("key", entry.getKey());
            obj.put("value", entry.getValue());
            obj.put("queryType", 1); // 等值
            queryParamArray.add(obj);
        }
        String filePath = storeDataUtils.buildFeatureValueDirPath(deviceName, featureName);

        OnlineQueryReqVO queryReq = new OnlineQueryReqVO();
        queryReq.setTableName(tableName);
        queryReq.setQueryParamVOs(queryParamArray.toJSONString());

        List<Map<String, Object>> resultList;
        try {
            resultList = onlineCodeService.queryListNoFormat(queryReq);
            if (!resultList.isEmpty()) {
                Map<String, Object>  metaData = resultList.get(0);
                metaData.put("bin_file_path", filePath);
                return resultList.get(0);
            }
        } catch (Exception e) {
            log.error("查询设备特征元信息失败：device={}, feature={}", deviceName, featureName, e);
        }

        // 未找到：新建记录
        filePath = filePath.replace("\\", "/");
        Map<String, Object> newRecord = new HashMap<>();
        newRecord.put("device_id", deviceName);
        newRecord.put("feature_item_id", featureName);
        newRecord.put("start_time", timestamp);
        newRecord.put("last_time", timestamp);
        newRecord.put("value_count", 0);
        newRecord.put("bin_file_path", filePath);
        newRecord.put("creator", 452);
        newRecord.put("updater", 452);

        try {
            Long recordId=  onlineCodeService.insertDataBackground(tableName, newRecord,true);
            newRecord.put("id",recordId);
            log.info("✅ 创建特征元信息成功：{}", newRecord);
        } catch (Exception e) {
            log.error("创建设备特征元信息失败：{}", newRecord, e);
        }

        return newRecord;
    }




    @Override
    public void updateFeatureMeta(Map<String, Object> updatedMeta) {
        String tableName = tenantSysConfigService.getConfigTableByName(
                TenantSysConfigContents.DIAGNOSIS_DEV_FEATURE_RECORD);
        if (tableName == null) {
            log.warn("❌ 未配置 DIAGNOSIS_DEV_FEATURE_META 表，跳过更新");
            return;
        }

        try {
            onlineCodeService.updateData(tableName, updatedMeta, false);
            log.info("✅ 更新设备特征元数据成功");
        } catch (Exception e) {
            log.error("更新设备特征元数据失败: {}", updatedMeta, e);
        }
    }


    @Override
    public Map<String, Object> getFeatureMeta(String deviceName, String featureName) {
        String tableName = tenantSysConfigService.getConfigTableByName(
                TenantSysConfigContents.DIAGNOSIS_DEV_FEATURE_RECORD);
        if (tableName == null) {
            log.warn("❌ 未配置 DIAGNOSIS_DEV_FEATURE_RECORD 表");
            return null;
        }

        try {
            JSONObject param1 = new JSONObject();
            param1.put("key", "device_id");
            param1.put("queryType", 1); // 精确匹配
            param1.put("value", deviceName);

            JSONObject param2 = new JSONObject();
            param2.put("key", "feature_name");
            param2.put("queryType", 1); // 精确匹配
            param2.put("value", featureName);

            JSONArray queryArray = new JSONArray();
            queryArray.add(param1);
            queryArray.add(param2);

            OnlineQueryReqVO queryReq = new OnlineQueryReqVO();
            queryReq.setTableName(tableName);
            queryReq.setQueryParamVOs(queryArray.toJSONString());

            List<Map<String, Object>> results = onlineCodeService.queryList(queryReq);
            if (!results.isEmpty()) {
                return results.get(0);
            }
        } catch (Exception e) {
            log.error("❌ 查询设备特征元信息失败: device={}, feature={}", deviceName, featureName, e);
        }

        return null;
    }

    /**
     * 故障诊断结果入库
     */
    @Override
    public void saveDiagnosisResult(String deviceName, String currentState, Map<String, Object> result) {
        String tableName = tenantSysConfigService.getConfigTableByName(
                TenantSysConfigContents.DIAGNOSIS_DEV_DIAGNOSIS_RESULT);
        if (tableName == null) {
            log.warn("⚠️ 未配置故障诊断结果表，跳过处理");
            return;
        }

        try {
            result.put("device_name", deviceName);
            result.put("eva_status", currentState);
            result.put("diagnose_time", LocalDateTime.now().toString());

            onlineCodeService.insertDataBackground(tableName, result,true);
            log.info("✅ 故障诊断结果已保存: device={}, state={}", deviceName, currentState);
        } catch (Exception e) {
            log.error("❌ 插入故障诊断结果失败: {}", result, e);
        }
    }

    @Override
    public List<Map<String, Object>> listFeatureItemsByDeviceName(String deviceName) {
        // 1. 查询设备ID
        String devTable = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DIAGNOSIS_DEV_MGR_CONFIG);
        if (devTable == null) {
            log.warn("❌ 未配置设备管理表 DIAGNOSIS_DEV_MGR_CONFIG");
            return Collections.emptyList();
        }

        String deviceId = null;
        try {
            JSONArray devQueryArray = new JSONArray();
            devQueryArray.add(buildQuery("device_name", 1, deviceName));

            OnlineQueryReqVO devQuery = new OnlineQueryReqVO();
            devQuery.setTableName(devTable);
            devQuery.setQueryParamVOs(devQueryArray.toJSONString());

            List<Map<String, Object>> devList = onlineCodeService.queryList(devQuery);
            if (devList.isEmpty()) {
                log.warn("📭 未找到设备: {}", deviceName);
                return Collections.emptyList();
            }

            deviceId = Objects.toString(devList.get(0).get("id"), null);
        } catch (Exception e) {
            log.error("❌ 查询设备ID失败: {}", deviceName, e);
            return Collections.emptyList();
        }

        // 2. 查设备特征记录，提取 feature_item_id
        String featureRecordTable = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DIAGNOSIS_DEV_FEATURE_RECORD);
        if (featureRecordTable == null) {
            log.warn("❌ 未配置 DIAGNOSIS_DEV_FEATURE_RECORD 表");
            return Collections.emptyList();
        }

        List<Long> featureIds = new ArrayList<>();
        try {
            JSONArray featureQueryArray = new JSONArray();
            featureQueryArray.add(buildQuery("device_id", 1, deviceId));

            OnlineQueryReqVO featureQuery = new OnlineQueryReqVO();
            featureQuery.setTableName(featureRecordTable);
            featureQuery.setQueryParamVOs(featureQueryArray.toJSONString());

            List<Map<String, Object>> featureRecords = onlineCodeService.queryList(featureQuery);
            for (Map<String, Object> rec : featureRecords) {
                Object fid = rec.get("feature_item_id");
                if (fid instanceof AssociationFormFieldVo) {
                    AssociationFormFieldVo fv = (AssociationFormFieldVo) fid;
                    featureIds.add((Long) fv.getValue());
                }
            }

            if (featureIds.isEmpty()) {
                log.info("📭 设备 {} 没有任何特征记录", deviceName);
                return Collections.emptyList();
            }
        } catch (Exception e) {
            log.error("❌ 查询设备特征记录失败: deviceId={}", deviceId, e);
            return Collections.emptyList();
        }

        // 3. 查询特征定义表
        String featureTypeTable = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DIAGNOSIS_FEATURE_TYPE);
        if (featureTypeTable == null) {
            log.warn("❌ 未配置 DIAGNOSIS_FEATURE_TYPE 表");
            return Collections.emptyList();
        }

        try {
            JSONObject queryObj = new JSONObject();
            queryObj.put("key", "id");
            queryObj.put("queryType", 7); // IN 查询
            queryObj.put("value", new ArrayList<>(featureIds));

            JSONArray featureTypeQuery = new JSONArray();
            featureTypeQuery.add(queryObj);

            OnlineQueryReqVO queryReq = new OnlineQueryReqVO();
            queryReq.setTableName(featureTypeTable);
            queryReq.setQueryParamVOs(featureTypeQuery.toJSONString());

            List<Map<String, Object>> rawList = onlineCodeService.queryList(queryReq);
            if (rawList == null || rawList.isEmpty()) return Collections.emptyList();

            String featureTypeFormId = BuildSqlUtils.getFormId(featureTypeTable);

            // 1. 批量查询 para_list 子表
            Map<Long, List<Map<String, Object>>> paraMap =
                    onlineCodeService.queryDynamicTableDataBatch(featureTypeFormId, "para_list", featureIds);

            // 2. 构造最终结果并去除系统字段
            List<Map<String, Object>> resultList = new ArrayList<>();

            for (Map<String, Object> rawRecord : rawList) {
                Long reid = (Long) (rawRecord.get("id"));
                // 主表字段过滤
                Map<String, Object> filteredRecord = filterSystemFields(rawRecord);
                // 子表字段过滤
                List<Map<String, Object>> paraList = paraMap.getOrDefault(reid, Collections.emptyList());
                List<Map<String, Object>> filteredParaList = paraList.stream()
                        .map(this::filterSystemFields)
                        .collect(Collectors.toList());

                filteredRecord.put("para_list", filteredParaList);

                resultList.add(filteredRecord);
            }

            return resultList;
        } catch (Exception e) {
            log.error("❌ 查询特征定义失败: featureIds={}", featureIds, e);
            return Collections.emptyList();
        }

    }

    private static final Set<String> SYSTEM_FIELDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "tenant_id", "creator", "creatorId",
                    "updater", "updaterId", "create_time",
                    "update_time", "deleted"
                    // 如需去掉 id，也可加上 "id"
            ))
    );

    private Map<String, Object> filterSystemFields(Map<String, Object> input) {
        return input.entrySet().stream()
                .filter(e -> !SYSTEM_FIELDS.contains(e.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private JSONObject buildQuery(String key, int type, Object value) {
        JSONObject obj = new JSONObject();
        obj.put("key", key);
        obj.put("queryType", type);
        obj.put("value", value);
        return obj;
    }



}
