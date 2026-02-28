package com.xlingdata.plugin.diagnosis.service.python;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Component
public class PythonFeatureClient {

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private TenantSysConfigService tenantSystemConfigService;

    @Autowired
    private OnlineCodeService onlineCodeService;

    /**
     * 调用 Python 接口计算特征值
     */
    public List<Map<String, Object>> computeFeaturesMultipartBinary(
            Map<String, byte[]> channelBinaryMap,
            Map<String, Map<String, Object>> pointMetaMap,
            List<Map<String, Object>> devFeatureList
            ) {

        String url = resolveInterfaceUrl(PythonApiCodes.COMPUTE_FEATURE);
        MultipartBodyBuilder builder = new MultipartBodyBuilder();

        log.info("📤 [Python 特征提取] 准备发送请求，共 {} 个通道", channelBinaryMap.size());

        for (Map.Entry<String, byte[]> entry : channelBinaryMap.entrySet()) {
            String channelId = entry.getKey();
            byte[] binary = entry.getValue();
            // ✅ 增加日志打印
            StringBuilder hexBuilder = new StringBuilder();
            for (int i = 0; i < Math.min(12, binary.length); i++) {
                hexBuilder.append(String.format("%02X ", binary[i]));
            }
            String hexPreview = hexBuilder.toString().trim();

            log.info("[JAVA 📤] 通道 {}：大小 = {} 字节，前12字节 HEX: {}", channelId, binary.length, hexPreview);

            builder.part("channel_" + channelId, new ByteArrayResource(binary))
                    .header("Content-Disposition", "form-data; name=channel_" + channelId + "; filename=channel_" + channelId + ".arrow")
                    .header("Content-Type", "application/octet-stream");
        }

        Map<String, Object> metaWrapper = new HashMap<>();
        metaWrapper.put("pointMetaMap", pointMetaMap);
        metaWrapper.put("devFeatureList", devFeatureList);

        String metaJsonStr = JSON.toJSONString(metaWrapper);

        builder.part("meta", metaJsonStr)
                .header("Content-Disposition", "form-data; name=meta")
                .header("Content-Type", "application/json");

        HttpEntity<MultiValueMap<String, HttpEntity<?>>> requestEntity =
                new HttpEntity<>(builder.build(), buildMultipartHeaders());

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.POST, requestEntity, String.class);

            log.info("✅ Python 返回结果简要（前300字符）: {}",
                    response.getBody() != null ? response.getBody().substring(0, Math.min(300, response.getBody().length())) : "无内容");

            // ✅ 正确的解析方式：结果是 List<Map<String, Object>>
            return JSON.parseObject(response.getBody(), new TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            log.error("调用 Python 特征提取服务失败", e);
            throw new RuntimeException("特征提取失败", e);
        }
    }

    private static String bytesToHexPreview(byte[] bytes, int maxLen) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(maxLen, bytes.length); i++) {
            sb.append(String.format("%02X ", bytes[i]));
        }
        return sb.toString().trim();
    }


    private HttpHeaders buildMultipartHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return headers;
    }

    /**
     * 调用 Python 状态评估服务
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> evaluateDeviceState(String deviceName, List<Map<String, Object>> channelFeatures) {
        String url = resolveInterfaceUrl(PythonApiCodes.EVALUATE_STATE);

        Map<String, Object> payload = new HashMap<>();
        payload.put("deviceName", deviceName);
        payload.put("features", channelFeatures);

        return postJson(url, payload, Map.class); // ⬅️ 返回 Map 类型
    }


    /**
     * 调用 Python 故障诊断服务
     */

    public Map<String, Object> diagnoseFault(String deviceName,
                                             List<Map<String, Object>> channelFeatures) {
        String url = resolveInterfaceUrl(PythonApiCodes.DIAGNOSE_FAULT);

        Map<String, Object> payload = new HashMap<>();
        payload.put("deviceName", deviceName);
        payload.put("features", channelFeatures);

        return postJson(url, payload, Map.class);
    }


    // ======================== 私有通用方法 ========================

    /**
     * 根据接口代码从配置表中获取完整 URL
     */
    private String resolveInterfaceUrl(String apiCode) {
        String tableName = tenantSystemConfigService.getConfigTableByName(
                TenantSysConfigContents.DIAGNOSIS_PY_API_CONFIG);
        if (tableName == null) {
            log.warn("未配置 Python 接口配置表");
            return null;
        }

        OnlineQueryReqVO queryReq = new OnlineQueryReqVO();
        queryReq.setTableName(tableName);
        queryReq.setFormId(BuildSqlUtils.getFormId(tableName));

        JSONObject param = JSONUtil.createObj();
        param.set("api_code", apiCode);
        param.set("enabled", "true");
        queryReq.setQueryParamVOs(param.toString());

        List<Map<String, Object>> configList = onlineCodeService.queryListNoFormat(queryReq);
        if (!configList.isEmpty()) {
            Map<String, Object> conf = configList.get(0);
            String host = Objects.toString(conf.get("host"), "");
            String path = Objects.toString(conf.get("path"), "");
            return host + path;
        }

        log.warn("未找到接口配置，api_code={}", apiCode);
        return null;
    }

    /**
     * 通用 JSON POST 调用方法
     */
    private <T> T postJson(String url, Object payload, Class<T> responseType) {
        if (url == null || url.isEmpty()) {
            throw new RuntimeException("请求 URL 为空，无法调用 Python 服务");
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Object> entity = new HttpEntity<>(payload, headers);

            ResponseEntity<T> response = restTemplate.exchange(url, HttpMethod.POST, entity, responseType);
            if (response.getStatusCode() == HttpStatus.OK) {
                return response.getBody();
            } else {
                throw new RuntimeException("调用失败: " + url + " 状态码: " + response.getStatusCode());
            }
        } catch (Exception e) {
            log.error("调用 Python 服务失败，URL={}，payload={}", url, payload, e);
            throw new RuntimeException("调用 Python 服务异常", e);
        }
    }

    /**
     * 通用 Python 服务调用接口：POST 请求，返回 JSON 对象
     *
     * @param apiCode Python API 编码（用于从配置表中获取完整 URL）
     * @param payload 请求体（Map 或对象）
     * @param responseType 返回值类型（Class，例如 Map.class、List.class）
     */
    public <T> T callPythonService(String apiCode, Object payload, Class<T> responseType) {
        String url = resolveInterfaceUrl(apiCode);
        return postJson(url, payload, responseType);
    }

}
