package com.xlingdata.plugin.evrepair.controller;

import cn.hutool.core.io.IoUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.infra.service.file.FileService;
import cn.iocoder.yudao.module.infra.service.file.RealAliOssClient;
import cn.iocoder.yudao.module.infra.util.FileUtils;
import com.xlingdata.plugin.evrepair.service.ReportUpdateService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/admin-api/external/evrepair/data")
public class ThirdPartyDataReceiverController {


    @Resource
    private FileService fileService;

    @Resource
    private RealAliOssClient realAliOssClient;

    @Resource
    private ReportUpdateService reportUpdateService;

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private Map<String, Object> buildResponse(String status, String message, String reportNo, String fileNameOrUrl) {
        Map<String, Object> resp = new HashMap<>();
        resp.put("status", status);
        resp.put("message", message);
        resp.put("reportNo", reportNo);
        resp.put("fileNameOrUrl", fileNameOrUrl);
        long timestamp = Instant.now().toEpochMilli();
        resp.put("timestamp", timestamp); // 机器用
        resp.put("time", LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault())
                .format(FORMATTER)); // 人类可读
        return resp;
    }
    /**
     * 提交方式一：上传文件 + 报告编号
     * Content-Type: multipart/form-data
     */
    @PostMapping("/report/file-upload")
    public ResponseEntity<?> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("reportNo") String reportNo){

        log.info("[file-upload] 接收到文件上传请求, reportNo={}, fileName={}, size={} bytes",
                reportNo,
                file != null ? file.getOriginalFilename() : "null",
                file != null ? file.getSize() : 0);

        if (file == null || file.isEmpty()) {
            log.warn("[file-upload] 上传失败：文件为空, reportNo={}", reportNo);
            return ResponseEntity.badRequest().body("上传文件不能为空");
        }

        if (reportNo == null || reportNo.isEmpty()) {
            log.warn("[file-upload] 上传失败：报告编号为空");
            return ResponseEntity.badRequest().body("报告编号不能为空");
        }
        String path = FileUtils.getOssFilePath(file.getOriginalFilename());
        String filePath = "";
        try {
            filePath =  realAliOssClient.upload(IoUtil.readBytes(file.getInputStream()),path);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        // TODO: 保存文件、记录报告编号等业务逻辑
        log.info("[file-upload] 文件上传处理完成, reportNo={}", reportNo);

        return ResponseEntity.ok(buildResponse("success", "上传成功", reportNo, filePath));
    }

    /**
     * 提交方式二：提交文件 URL + 报告编号
     * Content-Type: application/json
     * 请求体示例：{ "fileUrl": "https://example.com/file.pdf", "reportNo": "RPT-20250723-001" }
     */
    @PostMapping("/report/url-submit")
    public ResponseEntity<?> submitFileUrl(@RequestBody Map<String, String> body) {
        final String traceId = java.util.UUID.randomUUID().toString().replace("-", "");
        log.info("[url-submit][{}] raw-body={}", traceId, body);

        String fileUrl  = body.get("fileUrl");
        String reportNo = body.get("reportNo");
        log.info("[url-submit][{}] 接收到 URL 提交请求, reportNo={}, fileUrl={}", traceId, reportNo, fileUrl);

        if (StrUtil.isBlank(fileUrl)) {
            return ResponseEntity.badRequest().body(buildResponse("error", "文件 URL 不能为空", reportNo, null));
        }
        if (StrUtil.isBlank(reportNo)) {
            return ResponseEntity.badRequest().body(buildResponse("error", "报告编号不能为空", reportNo, null));
        }

        try {
            // Service 返回一个 Map，至少包含：reportNo、ossUrl
            Map<String, Object> result = reportUpdateService.handleUrlSubmit(reportNo, fileUrl, traceId);
            String ossUrl = (String) result.get("ossUrl");
            return ResponseEntity.ok(buildResponse("success", "URL 提交成功", reportNo, ossUrl));
        } catch (IllegalArgumentException e) {
            log.warn("[url-submit][{}] 业务校验失败: {}", traceId, e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(buildResponse("error", e.getMessage(), reportNo, null));
        } catch (Exception e) {
            log.error("[url-submit][{}] 服务器处理失败", traceId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(buildResponse("error", "服务器处理失败: " + safeMsg(e.getMessage()), reportNo, null));
        }
    }

    /** 对外提示用的安全消息（避免把堆栈/敏感细节直接回给前端） */
    private String safeMsg(String msg) {
        if (msg == null) return "";
        // 简单裁剪，防止过长
        return msg.length() > 200 ? msg.substring(0, 200) + "..." : msg;
    }



    private byte[] downloadFile(String fileUrl) throws IOException {
        try (InputStream in = new URL(fileUrl).openStream()) {
            return IoUtil.readBytes(in);
        }
    }


}