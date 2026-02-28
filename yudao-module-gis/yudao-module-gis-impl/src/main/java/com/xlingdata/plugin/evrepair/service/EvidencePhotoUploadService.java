package com.xlingdata.plugin.evrepair.service;


import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.framework.file.core.client.FileClient;
import cn.iocoder.yudao.module.infra.service.file.FileConfigService;
import cn.iocoder.yudao.module.lowcode.service.dataexchange.extra.PushDataExtraHandler;
import cn.iocoder.yudao.module.lowcode.util.OssPathUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.*;


import javax.annotation.Resource;

@Slf4j
@Service("evidencePhotoUploadService")
public class EvidencePhotoUploadService implements PushDataExtraHandler {

    @Resource
    private FileConfigService fileConfigService;

    @Resource
    private RestTemplate restTemplate; // 用于 HTTP 上传

    @Override
    @SuppressWarnings("unchecked")
    public void process(Map<String, Object> config, Object dataObject) {
        try {
            Map<String, Object> dataMap;

            // 1️⃣ 如果传入的是 List，取第一个元素
            if (dataObject instanceof List) {
                List<?> list = (List<?>) dataObject;
                if (list.isEmpty() || !(list.get(0) instanceof Map)) {
                    throw new IllegalArgumentException("传入的 List 为空或首元素不是 Map");
                }
                dataMap = (Map<String, Object>) list.get(0);
            }
            // 2️⃣ 如果直接是 Map
            else if (dataObject instanceof Map) {
                dataMap = (Map<String, Object>) dataObject;
            }
            // 3️⃣ 其他类型不支持
            else {
                throw new IllegalArgumentException("dataObject 必须是 Map 或 List<Map<String,Object>>");
            }

            String uploadUrl = buildRequestUrl(config);
            log.info("上传 URL: {}", uploadUrl);

            // 从主表和子表统一提取所有 URL
            List<String> imageUrls = extractAllImageUrls(dataMap);
            if (imageUrls.isEmpty()) {
                throw new RuntimeException("未找到需要上传的图片 URL");
            }

            // 下载所有图片
            FileClient client = fileConfigService.getMasterFileClient();
            List<byte[]> photoBytes = new ArrayList<>();
            for (String url : imageUrls) {
                try {
                    String objectKey = OssPathUtils.extractObjectKey(url);
                    byte[] content = client.getContent(objectKey);                    photoBytes.add(content);
                } catch (Exception e) {
                    log.warn("下载图片失败: url={}", url, e);
                }
            }
            if (photoBytes.isEmpty()) {
                throw new RuntimeException("所有图片下载失败，无法上传");
            }

            // 上传
            uploadPhotos(uploadUrl, dataMap, photoBytes);

        } catch (Exception e) {
            log.error("证据照片上传异常: {}", e.getMessage(), e);
        }
    }

    /**
     * 上传照片
     */
    private void uploadPhotos(String uploadUrl, Map<String, Object> dataMap, List<byte[]> photoBytes) {
        try {
            // 生成唯一请求编号
            String reqNo = String.format("REQ-%s-%03d",
                    new java.text.SimpleDateFormat("yyyyMMddHHmmssSSS").format(new Date()),
                    new java.util.Random().nextInt(1000));

            String detectReportNum = String.valueOf(dataMap.getOrDefault("repair_number", ""));

            // 1️⃣ 构造 multipart/form-data body
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("reqNo", reqNo);
            body.add("detectReportNum", detectReportNum);

            // 添加照片
            int index = 1;
            for (byte[] photo : photoBytes) {
                int finalIndex = index;
                body.add("photos", new ByteArrayResource(photo) {
                    @Override
                    public String getFilename() {
                        return "photo_" + finalIndex + ".jpg";
                    }
                });
                index++;
            }

            // 2️⃣ 设置 multipart/form-data header（去掉 charset）
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA); // 不会自动加 charset

            // 3️⃣ 发送请求
            HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.postForEntity(uploadUrl, requestEntity, String.class);

            // 4️⃣ 日志
            if (response.getStatusCode() == HttpStatus.OK) {
                log.info("照片上传成功: {}", response.getBody());
            } else {
                log.error("照片上传失败: 状态码={}, 响应={}", response.getStatusCode(), response.getBody());
            }
        } catch (Exception e) {
            log.error("照片上传异常: {}", e.getMessage(), e);
        }
    }



    /**
     * 提取所有 URL（支持主表、子表）
     */
    @SuppressWarnings("unchecked")
    private List<String> extractAllImageUrls(Map<String, Object> dataMap) {
        List<String> urls = new ArrayList<>();
        for (Map.Entry<String, Object> entry : dataMap.entrySet()) {
            Object value = entry.getValue();
            // 如果是子表（List<Map>）
            if (value instanceof List) {
                for (Object subObj : (List<?>) value) {
                    collectUrlsFromObject(subObj, urls);
                }
            } else {
                // 主表字段
                collectUrlsFromObject(value, urls);
            }
        }
        return urls;
    }

    /**
     * 递归收集 URL
     */
    @SuppressWarnings("unchecked")
    private void collectUrlsFromObject(Object obj, List<String> urls) {
        if (obj instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) obj;
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                Object value = entry.getValue();
                String key = entry.getKey();
                if (value instanceof String && key.toLowerCase().contains("url")) {
                    urls.add((String) value);
                } else {
                    collectUrlsFromObject(value, urls);
                }
            }
        } else if (obj instanceof List) {
            for (Object item : (List<?>) obj) {
                collectUrlsFromObject(item, urls);
            }
        }
    }

    /** 构造请求 URL */
    private String buildRequestUrl(Map<String, Object> config) {
        String extraParamsJson = (String) config.get("extra_params");
        if (extraParamsJson != null && !extraParamsJson.trim().isEmpty()) {
            try {
                Map<String, Object> extraParamsMap = JSONUtil.toBean(extraParamsJson, Map.class);
                Object uploadUrl = extraParamsMap.get("upload_url");
                if (uploadUrl != null && !String.valueOf(uploadUrl).trim().isEmpty()) {
                    String url = String.valueOf(uploadUrl).trim();
                    log.info("从 extra_params 中获取上传 URL: {}", url);
                    return url;
                }
            } catch (Exception e) {
                log.warn("解析 extra_params 失败: {}", e.getMessage());
            }
        }

        String protocol = (String) config.get("protocol_type");
        String serverUrl = (String) config.get("server_url");
        String port = (String) config.get("prot_no");
        String path = (String) config.get("request_path");

        StringBuilder urlBuilder = new StringBuilder();
        if (protocol != null && !protocol.isEmpty()) {
            urlBuilder.append(protocol).append("://");
        }
        urlBuilder.append(serverUrl);

        if (port != null && !port.trim().isEmpty()) {
            urlBuilder.append(":").append(port.trim());
        }

        if (path != null && !path.trim().isEmpty()) {
            if (!path.startsWith("/")) {
                urlBuilder.append("/");
            }
            urlBuilder.append(path.trim());
        }

        String url = urlBuilder.toString();
        log.info("构造请求URL: {}", url);
        return url;
    }
}


