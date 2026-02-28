package com.xlingdata.plugin.diagnosis.service.parse;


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
import org.apache.http.client.config.RequestConfig;
import org.apache.tomcat.util.http.fileupload.MultipartStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.Path;
import java.util.*;

import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;


@Service
@Slf4j
public class ParquetFetchHandler {

    @Autowired
    private TenantSysConfigService tenantSystemConfigService;

    @Autowired
    private OnlineCodeService onlineCodeService;

    /**
     * 主入口，根据文件路径从配置中解析协议版本 + 接口地址，并获取解析结果
     */
    public List<Map<String, Object>> fetchByFileName(Path path, Map<String, Object> parseConfig) throws Exception {
        if (parseConfig == null) {
            throw new RuntimeException("解析失败：未找到匹配的协议版本");
        }

        String filePath = path.toString();
        String devFileType = String.valueOf(parseConfig.get("dev_file_type"));

        // 获取解析接口URL
        String url = resolveInterfaceUrl(parseConfig);
        if (url == null) {
            throw new RuntimeException("未找到协议版本对应的接口配置：" + devFileType);
        }

        // 执行远程请求 + Parquet 数据解析
        return fetchAndParseParquet(url, filePath, devFileType);
    }





    /**
     * 根据协议版本（即接口编码），从 py_api_config 表中查出 host + path
     */
    private String resolveInterfaceUrl(Map<String, Object> parseConfig) {
        Object parserApiId = parseConfig.get("parser_api");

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

        if (parserApiId != null && !parserApiId.toString().isEmpty()) {
            // 按 parser_api 的 ID 精确查找
            param.set("id", parserApiId);
        } else {
            // 默认使用 api_code 为 parse_file 的配置
            param.set("api_code", "parse_file");
        }

        param.set("enabled", "true");
        queryReq.setQueryParamVOs(param.toString());

        List<Map<String, Object>> configList = onlineCodeService.queryListNoFormat(queryReq);
        if (!configList.isEmpty()) {
            Map<String, Object> conf = configList.get(0);
            String host = Objects.toString(conf.get("host"), "");
            String path = Objects.toString(conf.get("path"), "");
            return host + path;
        }

        log.warn("未找到接口配置，parser_api={}, fallback=api_code: parse_file", parserApiId);
        return null;
    }


    /**
     * 发送请求 + 下载 + 临时保存 + Parquet 解码
     */
    private List<Map<String, Object>> fetchAndParseParquet(String url, String filePath, String fileType) throws Exception {
        log.info("开始请求 Python 服务：url={}, filePath={}, fileType={}", url, filePath, fileType);

        ParquetResponseParts parts = fetchParquetParts(url, filePath, fileType);

        if (parts.getParquetData() == null || parts.getParquetData().length == 0) {
            log.warn("Python 服务返回空的 Parquet 数据");
            throw new RuntimeException("Python 服务未返回有效的 Parquet 字节流");
        }

        log.info("已获取 meta JSON（长度={}），Parquet 字节流大小={} 字节",
                parts.getMetaJson().length(), parts.getParquetData().length);

        // ✅ 使用 fastjson 解析 meta 列表
        String jsonText = parts.getMetaJson();
        int idx = jsonText.indexOf("[");
        if (idx > 0) {
            jsonText = jsonText.substring(idx); // 只保留从 '[' 开始的内容
        }

        List<Map<String, Object>> metaList = JSON.parseObject(jsonText,
                new TypeReference<List<Map<String, Object>>>() {});

        log.info("解析获得 meta 条数: {}", metaList.size());
        for (int i = 0; i < metaList.size(); i++) {
            log.debug("meta[{}]: {}", i, metaList.get(i));
        }

        Path currentDir = Paths.get("").toAbsolutePath(); // 获取当前运行目录
        Path tempDir = currentDir.resolve("ParquetBuffer"); // 可选：追加子目录
        Files.createDirectories(tempDir);
        Path tempFile = Files.createTempFile(tempDir, "parquet_", ".parquet");
        Files.write(tempFile, parts.getParquetData());
        log.info("Parquet 字节流已写入临时文件: {}", tempFile);

        try {
            List<Map<String, Object>> result = new ArrayList<>();

            result.addAll(ChannelRecordNormalizer.normalizeMetaList(metaList, fileType));
            List<Map<String, Object>> dataRecords = ArrowParquetReader.readParquetWithArrow(tempFile.toString());
            result.addAll(ChannelRecordNormalizer.normalizeDataList(dataRecords, fileType));

            log.info("最终解析结果，共 {} 条记录（含 meta 和 data）", result.size());
            return result;

        } catch (Exception e) {
            log.error("Parquet 文件解析异常: {}", tempFile, e);
            throw e;
        } finally {
            Files.deleteIfExists(tempFile);
            log.info("已删除临时文件: {}", tempFile);
        }
    }



    private ParquetResponseParts fetchParquetParts(String url, String filePath, String fileType) throws Exception {
        String fullUrl = url + "?file_path=" + URLEncoder.encode(filePath, "UTF-8") +
                "&file_type=" + URLEncoder.encode(fileType, "UTF-8");

        log.info("准备调用 Python 接口: {}", fullUrl);

        RequestConfig config = RequestConfig.custom()
                .setConnectTimeout(5000)
                .setSocketTimeout(15000)
                .build();

        try (CloseableHttpClient httpClient = HttpClients.custom().setDefaultRequestConfig(config).build();
             CloseableHttpResponse response = httpClient.execute(new HttpGet(fullUrl))) {

            int status = response.getStatusLine().getStatusCode();
            String contentType = response.getEntity().getContentType().getValue();
            byte[] fullBody = EntityUtils.toByteArray(response.getEntity());

            log.info("HTTP 响应状态码: {}", status);
            log.info("响应 Content-Type: {}", contentType);

            if (status != 200 || !contentType.contains("multipart/mixed")) {
                String text = new String(fullBody, StandardCharsets.UTF_8);
                throw new RuntimeException("响应异常: 状态码 = " + status + ", 内容 = " + text);
            }

            String boundary = contentType.split("boundary=")[1].trim();
            if (!boundary.startsWith("--")) {
                boundary = "--" + boundary;
            }

            ByteArrayInputStream input = new ByteArrayInputStream(fullBody);
            MultipartStream multipartStream = new MultipartStream(input, boundary.getBytes(StandardCharsets.UTF_8), 4096, null);

            boolean nextPart = multipartStream.skipPreamble();
            ByteArrayOutputStream metaOut = new ByteArrayOutputStream();
            ByteArrayOutputStream dataOut = new ByteArrayOutputStream();

            while (nextPart) {
                String headers = multipartStream.readHeaders();
                ByteArrayOutputStream partStream = new ByteArrayOutputStream();
                multipartStream.readBodyData(partStream);

                if (headers.contains("name=\"meta\"")) {
                    metaOut = partStream;
                } else if (headers.contains("name=\"data\"")) {
                    dataOut = partStream;
                }

                nextPart = multipartStream.readBoundary();
            }

            ParquetResponseParts parts = new ParquetResponseParts();
            parts.setMetaJson(new String(metaOut.toByteArray(), StandardCharsets.UTF_8));
            parts.setParquetData(dataOut.toByteArray());


            log.info("✅ 已成功拆分 meta 与 parquet 部分，meta 长度={}，data 长度={}",
                    parts.getMetaJson().length(), parts.getParquetData().length);
            return parts;
        }
    }





}
