package com.xlingdata.plugin.codegen.service;


import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.AssociationFormFieldVo;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import cn.iocoder.yudao.module.system.dal.dataobject.tenant.TenantSysConfigDO;
import com.xlingdata.plugin.codegen.dao.OnlineDataQueryHelper;
import com.xlingdata.plugin.codegen.service.support.TraceCodeRuleEngine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
public class TraceCodeGenerateService {

    @Autowired
    private TenantSysConfigService tenantSysConfigService;
    @Autowired
    private OnlineCodeService onlineCodeService;
    @Autowired
    private OnlineDataQueryHelper dataHelper;  // ← 统一查询入口

    @Autowired
    private TraceCodeRuleEngine ruleEngine;


    /**
     *
     * 入口：从“生成编码”请求出发，批量生成并批量落库追溯码，同时回写批次（追溯码管理）信息
     */

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> handleGenerateRequest(Map<String, Object> req) throws Exception {
        // 0) 基础校验
        validateGenerateRequest(req);

        // 1) 表名（直接定义本地变量）
        final String genReqTable     = getRequiredTableName(TenantSysConfigContents.GEN_REQ_TABLE);         // 9029
        final String materialTable   = getRequiredTableName(TenantSysConfigContents.MATERIAL_TABLE);        // 9021
        final String traceBatchTable = getRequiredTableName(TenantSysConfigContents.TRACE_BATCH_TABLE);     // 9023
        final String ruleMainTable   = getRequiredTableName(TenantSysConfigContents.CODE_RULE_MAIN_TABLE);  // 9041
        final String traceCodeItem   = getRequiredTableName(TenantSysConfigContents.TRACE_CODE_ITEM_TABLE); // 明细

        // 2) 物料上下文（9021）
        final Map<String, Object> materialCtx = loadMaterialCtx(req, materialTable);

        // 3) 规则主对象（9041）
        final Map<String, Object> ruleMain = loadRuleMain(materialCtx, ruleMainTable);

        // 4) 创建批次（9023）
        final Long batchId = createBatch(traceBatchTable, req, ruleMain, materialCtx);

        // 5) 生成编码 + 批量落库（明细表）
        final int qty = toInt(req.get("qty"), 1);
        final GeneratedPayload payload = generateAndPersistCodes(
                traceBatchTable, traceCodeItem, batchId, ruleMain, materialCtx, qty
        );

        // 6) 回写批次摘要
        updateBatchSummary(traceBatchTable, batchId, payload.batchResult);

        // 7) 回写物料统计（9021：total、unprinted、latestcode）
        updateMaterialStats(materialTable, materialCtx, qty, payload.codes);

        // 8) 返回结果（包含最新 materialCtx）
        return buildResult(batchId, qty, payload.codes, materialCtx);
    }

    /* ========================= 分 解 方 法 ========================= */

    private Map<String, Object> loadMaterialCtx(Map<String, Object> req, String materialTable) {
        return dataHelper.loadMaterialContext(req, materialTable);
    }

    private Map<String, Object> loadRuleMain(Map<String, Object> materialCtx, String ruleMainTable) {
        Map<String, Object> ruleMain = dataHelper.loadRuleDef(materialCtx, ruleMainTable);
        if (ruleMain == null || ruleMain.isEmpty()) {
            throw new IllegalStateException("未能装载规则定义（为空）");
        }
        return ruleMain;
    }

    private Long createBatch(String traceBatchTable,
                             Map<String, Object> req,
                             Map<String, Object> ruleMain,
                             Map<String, Object> materialCtx) {
        return ensureTraceBatch(traceBatchTable, req, ruleMain, materialCtx);
    }

    private GeneratedPayload generateAndPersistCodes(String traceBatchTable,
                                                     String traceCodeItemTable,
                                                     Long batchId,
                                                     Map<String, Object> ruleMain,
                                                     Map<String, Object> materialCtx,
                                                     int qty) {
        long step = Math.max(1L, asLong(ruleMain.get("seq_step"), 1L));
        Map<String, Object> batchRow  = onlineCodeService.queryListByIdNoFormat(traceBatchTable, batchId);
        long startSerial = asLong(batchRow.get("start_serial"), asLong(ruleMain.get("start_from"), 1L));

        Map<String, Object> br = ruleEngine.generateBatch(ruleMain, materialCtx, startSerial, step, qty);
        @SuppressWarnings("unchecked")
        List<String> codes = (List<String>) br.get("codes");

        List<Map<String, Object>> codeRows = new ArrayList<>(codes.size());
        for (String code : codes) {
            Map<String, Object> row = buildTraceCodeRowForInsert(
                    batchId,
                    (Long) materialCtx.get("id"),
                    code
            );
            codeRows.add(row);
        }
        onlineCodeService.batchInsertByDDL(traceCodeItemTable, codeRows);

        return new GeneratedPayload(br, codes);
    }

    private void updateBatchSummary(String traceBatchTable, Long batchId, Map<String, Object> batchResult) throws Exception {
        Map<String, Object> upd = new LinkedHashMap<>();
        upd.put("id",          batchId);
        upd.put("end_serial",  batchResult.get("end_serial"));
        upd.put("first_code",  batchResult.get("first_code"));
        upd.put("last_code",   batchResult.get("last_code"));
        upd.put("update_time", LocalDateTime.now());
        onlineCodeService.updateDataInternal(traceBatchTable, upd, false, false);
    }

    private void updateMaterialStats(String materialTable,
                                     Map<String, Object> materialCtx,
                                     int qty,
                                     List<String> codes) throws Exception {
        BigDecimal oldTotal     = toBd(materialCtx.get("total"));
        BigDecimal oldPrinted   = toBd(materialCtx.get("printed"));
        BigDecimal oldUnprinted = toBd(materialCtx.get("unprinted"));

        if (oldTotal == null)   oldTotal = BigDecimal.ZERO;
        if (oldPrinted == null) oldPrinted = BigDecimal.ZERO;
        if (oldUnprinted == null) {
            oldUnprinted = oldTotal.subtract(oldPrinted);
            if (oldUnprinted.signum() < 0) oldUnprinted = BigDecimal.ZERO;
        }

        BigDecimal inc = BigDecimal.valueOf(qty);
        BigDecimal newTotal     = oldTotal.add(inc);
        BigDecimal newUnprinted = oldUnprinted.add(inc);

        Map<String, Object> updMat = new LinkedHashMap<>();
        updMat.put("id",         materialCtx.get("id"));
        updMat.put("total",      newTotal);
        updMat.put("unprinted",  newUnprinted);
        if (codes != null && !codes.isEmpty()) {
            updMat.put("latest_code", codes.get(codes.size() - 1));
        }
        updMat.put("update_time", LocalDateTime.now());
        onlineCodeService.updateDataInternal(materialTable, updMat, false, false);

        materialCtx.put("total",      newTotal);
        materialCtx.put("unprinted",  newUnprinted);
        if (updMat.containsKey("latest_code")) {
            materialCtx.put("latest_code", updMat.get("latest_code"));
        }
    }

    private Map<String, Object> buildResult(Long batchId,
                                            int qty,
                                            List<String> codes,
                                            Map<String, Object> materialCtx) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success",  true);
        result.put("batch_id", batchId);
        result.put("count",    qty);
        if (codes != null && !codes.isEmpty()) {
            result.put("first_code", codes.get(0));
            result.put("last_code",  codes.get(codes.size() - 1));
        }
        result.put("material_ctx", materialCtx);
        return result;
    }

    private static class GeneratedPayload {
        final Map<String, Object> batchResult;
        final List<String> codes;
        GeneratedPayload(Map<String, Object> batchResult, List<String> codes) {
            this.batchResult = batchResult;
            this.codes = codes;
        }
    }

    private static BigDecimal toBd(Object v) {
        if (v == null) return null;
        if (v instanceof BigDecimal) return (BigDecimal) v;
        try {
            return new BigDecimal(String.valueOf(v));
        } catch (Exception e) {
            return null;
        }
    }


    // ======================== 占位：后续逐个补实现 ========================

    /** 校验：qty>0、customer_part_info 非空、rule_code 非空、produce_date 合法等 */
    /** 校验：qty>0、part_info 非空 */
    private void validateGenerateRequest(Map<String, Object> req) {
        // 校验 customer_part_info
        Object partInfo = req.get("customer_part_info");
        if (partInfo == null) {
            throw new IllegalArgumentException("缺少必要参数：customer_part_info");
        }
        if (partInfo instanceof Map) {
            Map<?, ?> partInfoMap = (Map<?, ?>) partInfo;
            if (!partInfoMap.containsKey("value") || partInfoMap.get("value") == null) {
                throw new IllegalArgumentException("customer_part_info.value 不能为空");
            }
        } else {
            // 如果不是 Map，则必须是非空字符串或数字
            if (!(partInfo instanceof String) && !(partInfo instanceof Number)) {
                throw new IllegalArgumentException("customer_part_info 类型非法");
            }
            String val = String.valueOf(partInfo).trim();
            if (val.isEmpty()) {
                throw new IllegalArgumentException("customer_part_info 不能为空");
            }
        }

        // 校验 qty
        Object qtyObj = req.get("qty");
        if (qtyObj == null) {
            throw new IllegalArgumentException("缺少必要参数：qty");
        }
        int qty = toInt(qtyObj, -1);
        if (qty <= 0) {
            throw new IllegalArgumentException("qty 必须为正整数");
        }
    }


    @SuppressWarnings("unchecked")
    private Long ensureTraceBatch(String traceBatchTable,
                                  Map<String, Object> req,           // 这里只用 qty
                                  Map<String, Object> ruleMain,      // 规则主对象：直接是 Map
                                  Map<String, Object> materialCtx) { // 物料上下文：来自 9021 的整行
        if (ruleMain == null || ruleMain.isEmpty()) {
            throw new IllegalArgumentException("规则主对象为空");
        }
        if (materialCtx == null || materialCtx.isEmpty()) {
            throw new IllegalArgumentException("物料上下文为空");
        }

        // 1) 计算本次 prefix & date_code
        final String prefix   = ruleEngine.buildPrefix(ruleMain,  materialCtx);
        final String dateCode = ruleEngine.firstDateCode(ruleMain,  materialCtx);

        // 2) 查询同物料 + 同规则的上一条批次
        // 2) 查询相同 prefix + dateCode 的上一条批次
        Map<String, Object> prevBatch = null;
        try {
            OnlineQueryReqVO q = new OnlineQueryReqVO();
            q.setTableName(traceBatchTable);
            q.setFormId(BuildSqlUtils.getFormId(traceBatchTable));

            Map<String, Object> filters = new LinkedHashMap<>();
            // 按 prefix 查询
            filters.put("prefix", prefix);
            // 按 dateCode 查询
            filters.put("date_code", dateCode);

            q.setQueryParamVOs(JSONUtil.toJsonStr(filters));
            List<Map<String, Object>> list = onlineCodeService.queryList(q);
            if (list != null && !list.isEmpty()) {
                prevBatch = list.get(0);
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("查询批次异常", e);
        }


        // 3) 计算本次起始序列
        long startFrom = asLong(ruleMain.get("start_from"), 1L);
        long step      = Math.max(1L, asLong(ruleMain.get("seq_step"), 1L));
        Long startSerial = startFrom;

        if (prevBatch != null) {
            String prevPrefix   = String.valueOf(prevBatch.get("prefix"));
            String prevDateCode = String.valueOf(prevBatch.get("date_code"));
            Long   prevRuleId   = toLong(prevBatch.get("rule_id"));
            Long   currentRuleId = toLong(ruleMain.get("id"));

            // 同 prefix + date_code + rule_id 才续号
            if (Objects.equals(prefix, prevPrefix) &&
                    Objects.equals(dateCode, prevDateCode) &&
                    Objects.equals(prevRuleId, currentRuleId)) {
                Long prevEndSerial = asLong(prevBatch.get("end_serial"), 0);
                if (prevEndSerial != null) {
                    startSerial = prevEndSerial + step;
                }
            }
        }

        // 4) 组装本次批次数据
        final int qty = toInt(req.get("qty"), 1);
        Map<String, Object> row = new LinkedHashMap<>();

        // —— 业务抬头（都来自 materialCtx）——
        row.put("client_name",          materialCtx.get("material_client"));
        row.put("project_name",         materialCtx.get("material_project"));

        // client_material_name（关联 9021）
        AssociationFormFieldVo materialAssocForSave = new AssociationFormFieldVo();
        materialAssocForSave.setValue(String.valueOf(materialCtx.get("id")));
        materialAssocForSave.setFormId(BuildSqlUtils.getFormId(getRequiredTableName(TenantSysConfigContents.MATERIAL_TABLE)));
        row.put("client_material_name", materialAssocForSave);

        row.put("kpt_material_code",    materialCtx.get("material_code"));
        row.put("material_name",        materialCtx.get("material_name"));
        row.put("cavity_number",        materialCtx.get("mold_number"));
        row.put("version",              materialCtx.get("version"));

        // —— 规则快照（来自 ruleMain）——
        row.put("coding_rule", String.valueOf(ruleMain.get("rule_code")));
        row.put("rule_id",     toLong(ruleMain.get("id")));

        // —— 本次上下文 ——
        String traceDateStr = new java.text.SimpleDateFormat("yyyy-MM-dd").format(new Date());
        row.put("trace_date", traceDateStr);
        row.put("date_code",  dateCode);
        row.put("prefix",     prefix);

        // 批次摘要
        row.put("gen_qty",       qty);
        row.put("start_serial",  startSerial);

        try {
            return onlineCodeService.insertData(traceBatchTable, row);
        } catch (Exception e) {
            throw new IllegalStateException("创建追溯码批次失败: " + e.getMessage(), e);
        }
    }


    /* —— 从完整码中按规则解析“序列号”的工具 —— */
    private static Long extractSerialByRule(Map<String, Object> ruleMain, String code, String prefix) {
        if (code == null) return null;

        int len  = (int) asLong(ruleMain.get("seq_length"), 0L);
        if (len <= 0) return null;

        int base = (int) asLong(ruleMain.get("seq_base"), 10L);
        if (base < 2 || base > 36) base = 10;

        String pos = ruleMain.get("seq_position") == null ? "END" : String.valueOf(ruleMain.get("seq_position")).toUpperCase(Locale.ROOT);
        String seg;

        switch (pos) {
            case "BEGIN":
                if (code.length() < len) return null;
                seg = code.substring(0, len);
                break;
            case "CUSTOM":
                if (prefix != null && code.startsWith(prefix) && code.length() >= prefix.length() + len) {
                    seg = code.substring(prefix.length(), prefix.length() + len);
                } else {
                    if (code.length() < len) return null;
                    seg = code.substring(code.length() - len);
                }
                break;
            case "END":
            default:
                if (code.length() < len) return null;
                seg = code.substring(code.length() - len);
                break;
        }

        // 去掉左侧填充字符（默认 '0'）
        String padChar = ruleMain.get("pad_char") == null ? "0" : String.valueOf(ruleMain.get("pad_char"));
        if (!padChar.isEmpty()) {
            char p = padChar.charAt(0);
            int i = 0;
            while (i < seg.length() && seg.charAt(i) == p) i++;
            seg = seg.substring(i);
        }
        if (seg.isEmpty()) seg = "0";

        try {
            return Long.parseLong(seg, base);
        } catch (Exception e) {
            return null;
        }
    }



    /** 构造 9024 的插入行（仅构造，不执行写库；真正插入在 batchInsertTraceCodes） */
    private Map<String, Object> buildTraceCodeRowForInsert(
                                                           Long batchId,
                                                           Long materialId,
                                                           String code) {
        if (batchId == null) {
            throw new IllegalArgumentException("batchId 不能为空");
        }
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("barcode 不能为空");
        }

        Map<String, Object> row = new LinkedHashMap<>();
        // 关联字段（9024.batch_no -> 9023.id）：为避免 varchar/关联写入歧义，这里直接写成字符串
        row.put("batch_no", String.valueOf(batchId));
        // 编码内容
        row.put("barcode", code);

        row.put("material_id",materialId);
        // 打印状态默认未打印
        row.put("print_status", "unprinted");

        // 如后续扩展了 9024 表（例如增加 serial / prefix / date_code 等），可从 ctx 取值追加：
        // if (ctx != null) {
        //     Object serial = ctx.get("serial");
        //     if (serial != null) row.put("serial", String.valueOf(serial));
        //     Object prefix = ctx.get("prefix");
        //     if (prefix != null) row.put("prefix", String.valueOf(prefix));
        //     Object dateCode = ctx.get("date_code");
        //     if (dateCode != null) row.put("date_code", String.valueOf(dateCode));
        // }

        return row;
    }

    /**
     * 批量插入追溯码（9024）
     *  - 若平台有 batchInsert 接口，优先使用；
     *  - 若没有，则在此方法里降级为循环 insertData（但保持“对外仍是批量”的语义）。
     * @return 插入成功的主键 id 列表（与 codeRows 顺序一一对应，若无法获取可返回空列表）
     */
    private List<Long> batchInsertTraceCodes(String traceCodeMain,
                                             List<Map<String, Object>> codeRows) {
        throw new UnsupportedOperationException("TODO batchInsertTraceCodes");
    }



    // ======================== 工具 & 表名解析 ========================

    /** 按系统配置解析表名：为空直接抛错（与平台约束一致） */
    private String getRequiredTableName(TenantSysConfigContents configKey) {
        TenantSysConfigDO cfg = tenantSysConfigService.getConfigDOByName(configKey);
        if (cfg == null || cfg.getTableName() == null || cfg.getTableName().isEmpty()) {
            throw new IllegalStateException("配置表未设置或表名为空: " + configKey);
        }
        return cfg.getTableName();
    }


    private static void putIfNotBlank(Map<String, Object> m, String k, String v) {
        if (v != null && !v.trim().isEmpty()) m.put(k, v);
    }
    private static String strOr(Object a, Object b) {
        String s = (a == null) ? null : String.valueOf(a);
        if (s != null && !s.trim().isEmpty()) return s;
        return (b == null) ? null : String.valueOf(b);
    }
    private static Long toLong(Object v) {
        if (v == null) return null;
        try { return Long.valueOf(String.valueOf(v)); } catch (Exception e) { return null; }
    }
    private static int toInt(Object v, int dft) {
        if (v == null) return dft;
        if (v instanceof Number) return ((Number) v).intValue();
        try { return Integer.parseInt(String.valueOf(v)); } catch (Exception e) { return dft; }
    }
    private static long asLong(Object v, long dft) {
        Long x = toLong(v);
        return x == null ? dft : x;
    }
    private static java.util.Date asDate(Object v) {
        if (v == null) return null;
        if (v instanceof java.util.Date) return (java.util.Date) v;
        try {
            String s = String.valueOf(v).trim();
            if (s.matches("\\d{8}")) return new java.text.SimpleDateFormat("yyyyMMdd").parse(s);
            return java.sql.Date.valueOf(s); // yyyy-MM-dd
        } catch (Exception ignore) { return null; }
    }

}
