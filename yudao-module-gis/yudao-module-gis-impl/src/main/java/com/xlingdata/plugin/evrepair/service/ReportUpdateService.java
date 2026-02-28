package com.xlingdata.plugin.evrepair.service;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.infra.service.file.FileService;
import cn.iocoder.yudao.module.infra.service.file.RealAliOssClient;
import cn.iocoder.yudao.module.infra.util.FileUtils;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

@Service
@Slf4j
public class ReportUpdateService {

    @Resource
    private TenantSysConfigService tenantSystemConfigService;

    @Resource
    private OnlineCodeService onlineCodeService;
    @Resource
    private RealAliOssClient realAliOssClient;

    @Resource
    private FileService fileService;


    /**
     * 处理 URL 提交：下载 → 查记录(拿 VIN) → 命名(vin+日期) → 上传 → 回写
     * @return Map: { "reportNo": xxx, "ossUrl": xxx }
     */
    public Map<String, Object> handleUrlSubmit(String reportNo, String fileUrl, String traceId) throws Exception {
        if (StrUtil.isBlank(reportNo)) throw new IllegalArgumentException("报告编号不能为空");
        if (StrUtil.isBlank(fileUrl))  throw new IllegalArgumentException("文件 URL 不能为空");

        // 1) 下载
        long t0 = System.currentTimeMillis();
        byte[] fileBytes = downloadFile(fileUrl);
        long cost = System.currentTimeMillis() - t0;
        if (fileBytes == null || fileBytes.length == 0) {
            log.warn("[url-submit][{}] 下载失败或内容为空, url={}, cost={}ms", traceId, fileUrl, cost);
            throw new IllegalArgumentException("无法下载文件或文件内容为空");
        }
        log.info("[url-submit][{}] 下载完成, size={} bytes, cost={}ms", traceId, fileBytes.length, cost);

        // 2) 按报告编号查记录（拿 VIN）
        RecordContext rc = findRecordByReportNo(reportNo);
        if (StrUtil.isBlank(rc.vinNumber)) {
            throw new IllegalArgumentException("记录中缺少车架号(vin_number)，无法命名和入库");
        }

        // 3) 命名：vin + 日期（与附件 name 保持一致）
        String dateStr  = DateUtil.format(DateUtil.date(), "yyyyMMdd");
        String fileName = rc.vinNumber + "-" + dateStr + ".pdf";

        // 4) 上传 OSS（路径用你们统一规则）
        String ossPath = FileUtils.getOssFilePath(fileName);
        String ossUrl  = fileService.createFileByAliClient(ossPath, fileBytes);
        log.info("[url-submit][{}] 上传 OSS 成功, ossUrl={}, bytes={}", traceId, ossUrl, fileBytes.length);

        // 5) 回写记录（状态 + 附件 JSON）
        updateRecordAttachment(rc, fileName, ossUrl);

        // 返回 Map（不用 DTO）
        Map<String, Object> out = new HashMap<>();
        out.put("reportNo", reportNo);
        out.put("ossUrl", ossUrl);
        return out;
    }

    // ---------- 子步骤 ----------

    private byte[] downloadFile(String url) {
        return HttpRequest.get(url).timeout(15000).execute().bodyBytes();
    }

    private RecordContext findRecordByReportNo(String reportNo) throws Exception {
        String reportTable = tenantSystemConfigService
                .getConfigTableByName(TenantSysConfigContents.FORM_REPORT_RECORD_TABLE);
        if (reportTable == null) {
            log.error("配置表 FORM_REPORT_RECORD_TABLE 未设置");
            throw new IllegalStateException("配置表 FORM_REPORT_RECORD_TABLE 未设置");
        }

        OnlineQueryReqVO queryVO = new OnlineQueryReqVO();
        queryVO.setTableName(reportTable);
        queryVO.setFormId(BuildSqlUtils.getFormId(reportTable));
        // 注意：这里用 repair_number 做等值查询（如你库中字段不同，改成真实字段）
        queryVO.setQueryParamVOs(JSONUtil.createObj()
                .set("repair_number", reportNo)
                .toString());

        List<Map<String, Object>> list = onlineCodeService.queryListNoFormat(queryVO);
        if (list == null || list.isEmpty()) {
            throw new IllegalArgumentException("未找到对应的维修/报告记录");
        }
        Map<String, Object> record = list.get(0);

        RecordContext rc = new RecordContext();
        rc.tableName = reportTable;
        rc.id        = String.valueOf(record.get("id"));
        rc.vinNumber = toStr(record.get("vin_number"));
        rc.raw       = record;
        log.info("[updateReport] 查询到维修记录, table={}, id={}, vin={}", rc.tableName, rc.id, rc.vinNumber);
        return rc;
    }

    /**
     * 在原记录基础上追加附件并更新状态，保留所有原始字段。
     */


    @SuppressWarnings("unchecked")
    private void updateRecordAttachment(RecordContext rc, String fileName, String ossUrl) throws Exception {
        Map<String, Object> newAttachment = new HashMap<>();
        newAttachment.put("name", fileName);
        newAttachment.put("id", genRandomId());
        newAttachment.put("url", ossUrl);

        List<Map<String, Object>> attachmentList = new ArrayList<>();
        Object oldVal = rc.raw != null ? rc.raw.get("quality_check_report") : null;

        if (oldVal instanceof List) {
            attachmentList.addAll((List<Map<String, Object>>) oldVal);
        } else if (oldVal instanceof String && !((String) oldVal).isEmpty()) {
            try {
                // ✅ 用 TypeReference 解析为强类型 List<Map<String,Object>>
                List<Map<String, Object>> parsed = JSONUtil.toBean(
                        (String) oldVal,
                        new TypeReference<List<Map<String, Object>>>() {},
                        true
                );
                if (parsed != null) attachmentList.addAll(parsed);
            } catch (Exception e) {
                log.warn("[updateReport] 原附件字段不是标准 JSON 数组，忽略解析: {}", oldVal);
            }
        }

        attachmentList.add(newAttachment);

        Map<String, Object> updateMap = new HashMap<>();
        if (rc.raw != null) updateMap.putAll(rc.raw); // 保留原数据
        updateMap.put("id", rc.id);
        updateMap.put("reportget_status", "1");
        updateMap.put("quality_check_report", attachmentList);

        onlineCodeService.updateDataInternal(rc.tableName, updateMap, false, true);
        log.info("[updateReport] 记录更新完成, id={}, 新增附件={}, 附件总数={}",
                rc.id, fileName, attachmentList.size());
    }




    // ---------- 工具 ----------

    private long genRandomId() {
        // 正数 long 随机
        return Math.abs(java.util.UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE);
    }

    private String toStr(Object o) {
        return o == null ? null : new String(String.valueOf(o).getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }

    private static class RecordContext {
        String tableName;
        String id;
        String vinNumber;
        Map<String, Object> raw;
    }
}


