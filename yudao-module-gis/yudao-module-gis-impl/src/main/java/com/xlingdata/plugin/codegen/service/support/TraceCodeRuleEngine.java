package com.xlingdata.plugin.codegen.service.support;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.AssociationFormFieldVo;
import com.xlingdata.plugin.codegen.dao.OnlineDataQueryHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 编码生成引擎：
 * - 负责按规则主对象(ruleMain) + 物料上下文(materialCtx) 计算各段值、拼接前缀、安置序列号、统一大小写
 * - 对外提供两个接口：
 *    1) generateOne(...)   生成一条
 *    2) generateBatch(...) 一次性生成整批（返回Map）
 *
 * 本版严格执行“序列容量校验”：
 * - 若 base/len 决定的最大值无法覆盖本批(startSerial, step, qty)的最大序列号，则直接抛错；
 * - formatSerial 不再做超长截断，发现长度超限直接抛错；
 */
@Component
@RequiredArgsConstructor
public class TraceCodeRuleEngine {

    /** 仅用于展开关联字段（AssociationFormFieldVo -> 完整对象） */
    private final OnlineDataQueryHelper dataHelper;

    // ====================== 对外接口 ======================

    /** 生成一条：按段求值 -> 放置序列 -> 统一大小写 */
    public String generateOne(Map<String, Object> ruleMain,
                              Map<String, Object> materialCtx,
                              long serialValue) {
        // 段值快照（按 order_no 排序）
        List<Map<String, Object>> segValues = computeSegmentValues(ruleMain, materialCtx);
        // 单条不做容量检查；如超长会在 formatSerial 中抛异常
        String seq  = formatSerial(ruleMain, serialValue);
        String code = assembleWithSerial(ruleMain, segValues, seq);

        // 整体大小写
        String tt = str(ruleMain.get("text_transform"));
        if ("1".equals(tt) || "UPPER".equalsIgnoreCase(tt)) return code.toUpperCase();
        if ("2".equals(tt) || "LOWER".equalsIgnoreCase(tt)) return code.toLowerCase();
        return code;
    }

    /**
     * 批量生成：返回 Map，包含 codes/serials/first_code/last_code/start_serial/end_serial/prefix/date_code
     * 会在生成前进行一次“容量校验”，不满足则抛异常，杜绝回绕/截断。
     */
    public Map<String, Object> generateBatch(Map<String, Object> ruleMain,
                                             Map<String, Object> materialCtx,
                                             long startSerial,
                                             long step,
                                             int qty) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> codes   = new ArrayList<>(Math.max(0, qty));
        List<Long>   serials = new ArrayList<>(Math.max(0, qty));
        out.put("codes", codes);
        out.put("serials", serials);

        if (qty <= 0) {
            out.put("first_code", null);
            out.put("last_code",  null);
            out.put("start_serial", startSerial);
            out.put("end_serial",   startSerial - 1);
            out.put("prefix",    buildPrefix(ruleMain, materialCtx));
            out.put("date_code", firstDateCode(ruleMain, materialCtx));
            return out;
        }
        if (step <= 0) step = 1L;

        // —— 批次级段值快照（同一批次稳定不变） —— //
        List<Map<String, Object>> segValues = computeSegmentValues(ruleMain, materialCtx);
        final String prefixOnly = concatValues(segValues);           // 纯展示/回写
        final String dateCode   = firstDateCode(ruleMain, materialCtx);
        out.put("prefix",       prefixOnly);
        out.put("date_code",    dateCode);
        out.put("start_serial", startSerial);

        // —— 容量校验：超过 base/len 上限直接抛异常 —— //
        ensureCapacityOrThrow(ruleMain, startSerial, step, qty);

        // —— 大小写策略 —— //
        String tt = str(ruleMain.get("text_transform"));
        boolean toUpper = "1".equals(tt) || "UPPER".equalsIgnoreCase(tt);
        boolean toLower = "2".equals(tt) || "LOWER".equalsIgnoreCase(tt);

        // —— 生成循环（不会出现超限，因为已通过容量校验） —— //
        for (int i = 0; i < qty; i++) {
            long serial = startSerial + i * step;

            String seq  = formatSerial(ruleMain, serial);
            String code = assembleWithSerial(ruleMain, segValues, seq);
            if (toUpper) code = code.toUpperCase();
            else if (toLower) code = code.toLowerCase();

            serials.add(serial);
            codes.add(code);
        }

        out.put("first_code", codes.get(0));
        out.put("last_code",  codes.get(codes.size() - 1));
        out.put("end_serial", startSerial + (qty - 1L) * step);
        return out;
    }

    // ====================== 前缀与段值（按 order_no） ======================

    /** 生成“仅前缀”（不含序列号），严格按 order_no 把段值拼起来 */
    public String buildPrefix(Map<String, Object> ruleMain,
                              Map<String, Object> materialCtx) {
        List<Map<String, Object>> segValues = computeSegmentValues(ruleMain, materialCtx);
        return concatValues(segValues);
    }

    /** 取首个日期段（按 order_no），用于批次摘要 date_code */
    public String firstDateCode(Map<String, Object> ruleMain,
                                Map<String, Object> materialCtx) {
        List<Map<String, Object>> segs = readAndSortSegments(ruleMain.get("segments"));
        if (segs == null) return null;
        for (Map<String, Object> seg : segs) {
            if (isDateSegment(seg)) {
                return resolveDateSegment(seg, materialCtx);
            }
        }
        return null;
    }

    /** 计算各段值（已排序），输出 [{order_no:int, value:String}] */
    private List<Map<String, Object>> computeSegmentValues(Map<String, Object> ruleMain,
                                                           Map<String, Object> materialCtx) {
        List<Map<String, Object>> segDefs = readAndSortSegments(ruleMain.get("segments"));
        List<Map<String, Object>> out = new ArrayList<>(segDefs.size());
        for (Map<String, Object> seg : segDefs) {
            String v = resolveSegmentValue(seg, materialCtx);
            Map<String, Object> item = new HashMap<>(2);
            item.put("order_no", toInt(seg.get("order_no"), 0));
            item.put("value", v == null ? "" : v);
            out.add(item);
        }
        return out;
    }

    /** 把已排序段值拼接为字符串 */
    private String concatValues(List<Map<String, Object>> segValues) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> it : segValues) {
            sb.append(String.valueOf(it.get("value")));
        }
        return sb.toString();
    }

    /**
     * 按 BEGIN/END/CUSTOM(基于段顺序) 放置序列号，合成最终编码
     */
    private String assembleWithSerial(Map<String, Object> ruleMain,
                                      List<Map<String, Object>> segValues,
                                      String serial) {
        String pos = str(ruleMain.get("seq_position")); // 0/BEGIN, 1/END, 2/CUSTOM
        String delimiter = str(ruleMain.get("seq_delimiter")); // 新增连接符字段
        boolean hasDelimiter = delimiter != null && !delimiter.isEmpty();

        List<String> parts = new ArrayList<>();

        if ("0".equals(pos) || "BEGIN".equalsIgnoreCase(pos)) {
            parts.add(serial);
            for (Map<String, Object> it : segValues) {
                parts.add(String.valueOf(it.get("value")));
            }
            return joinParts(parts, delimiter, hasDelimiter);
        }

        if ("1".equals(pos) || "END".equalsIgnoreCase(pos) || pos == null) {
            for (Map<String, Object> it : segValues) {
                parts.add(String.valueOf(it.get("value")));
            }
            parts.add(serial);
            return joinParts(parts, delimiter, hasDelimiter);
        }

        // CUSTOM：基于段顺序阈值插入
        int cutOrder = toInt(ruleMain.get("seq_order_no"), Integer.MAX_VALUE);
        boolean inserted = false;
        for (Map<String, Object> it : segValues) {
            int cur = toInt(it.get("order_no"), 0);
            if (!inserted && cur > cutOrder) {
                parts.add(serial);
                inserted = true;
            }
            parts.add(String.valueOf(it.get("value")));
        }
        if (!inserted) parts.add(serial);
        return joinParts(parts, delimiter, hasDelimiter);
    }

    /**
     * 辅助方法：按连接符拼接
     */
    private String joinParts(List<String> parts, String delimiter, boolean hasDelimiter) {
        if (hasDelimiter) {
            return String.join(delimiter, parts);
        } else {
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                sb.append(p);
            }
            return sb.toString();
        }
    }


    // ====================== 段值求解 ======================

    /** 统一段值求解：优先判断是否日期/变量段，默认常量段 */
    public String resolveSegmentValue(Map<String, Object> seg,
                                      Map<String, Object> materialCtx) {
        if (seg == null) return "";
        // 日期段
        if (seg.get("date_seg_obj") instanceof Map || seg.get("date_seg_ref") instanceof AssociationFormFieldVo) {
            return resolveDateSegment(seg, materialCtx);
        }
        // 变量段
        if (seg.get("field_seg_obj") instanceof Map || seg.get("field_seg_ref") instanceof AssociationFormFieldVo) {
            return resolveFieldSegment(seg, materialCtx);
        }
        // 常量段
        return str(seg.get("const_value"));
    }

    /** 日期段：支持 FIXED / FIELD / NOW */
    private String resolveDateSegment(Map<String, Object> seg,
                                      Map<String, Object> materialCtx) {
        Map<String, Object> dateCfg = asMap(seg.get("date_seg_obj"));
        if (dateCfg == null) {
            Object ref = seg.get("date_seg_ref");
            if (ref instanceof AssociationFormFieldVo) {
                dateCfg = dataHelper.expandAssoc(ref);
                if (dateCfg != null) seg.put("date_seg_obj", dateCfg); // 缓存展开结果
            }
        }
        if (dateCfg == null) return "";

        Date base = pickDateBase(dateCfg, materialCtx);
        String pattern = resolveDatePattern(dateCfg);
        return (base == null || pattern == null) ? "" : DateUtil.format(base, pattern);
    }

    /** 变量段：从 materialCtx 取 ref_field，对空按 missing_policy 处理，并做长度/填充/截断/大小写 */
    private String resolveFieldSegment(Map<String, Object> seg,
                                       Map<String, Object> materialCtx) {
        Map<String, Object> cfg = asMap(seg.get("field_seg_obj"));
        if (cfg == null) {
            Object ref = seg.get("field_seg_ref");
            if (ref instanceof AssociationFormFieldVo) {
                cfg = dataHelper.expandAssoc(ref);
                if (cfg != null) seg.put("field_seg_obj", cfg); // 缓存展开结果
            }
        }
        if (cfg == null) return "";

        String refField = str(cfg.get("ref_field"));
        Object raw = pickFieldValue(refField, materialCtx);
        String val = (raw == null) ? str(cfg.get("default_value")) : String.valueOf(raw);

        // 空值策略
        String missing = str(cfg.get("missing_policy"));
        if (StrUtil.isBlank(val)) {
            if ("EMPTY".equalsIgnoreCase(missing))        val = "";
            else if ("DEFAULT".equalsIgnoreCase(missing)) val = str(cfg.get("default_value"));
        }
        return applyLengthPadCutTransform(val, cfg);
    }

    /** 读取并按 order_no 排序 segments；缺失时按插入顺序；非法时置 0 */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> readAndSortSegments(Object segments) {
        if (!(segments instanceof List)) return Collections.emptyList();
        List<Map<String, Object>> segs = new ArrayList<>();
        for (Object o : (List<?>) segments) {
            if (o instanceof Map) segs.add((Map<String, Object>) o);
        }
        segs.sort(Comparator.comparingInt(m -> toInt(m.get("order_no"), 0)));
        return segs;
    }

    // ====================== 序列 & 容量校验 ======================

    /** 批量前的容量校验：若 lastCandidate 超过 base/len 上限则抛异常 */
    private void ensureCapacityOrThrow(Map<String, Object> ruleMain,
                                       long startSerial,
                                       long step,
                                       int qty) {
        int base = Math.max(2, Math.min(36, toInt(ruleMain.get("seq_base"), 10)));
        int len  = toInt(ruleMain.get("seq_length"), 0);

        // len<=0 视为无限容量，不做限制
        if (len <= 0) return;

        if (step <= 0) step = 1L;

        long max = maxSerialForLen(base, len);                  // 例如 10^4 - 1 = 9999
        long lastCandidate = startSerial + (qty - 1L) * step;   // 本批最高将用到的数值

        if (lastCandidate > max) {
            String msg = String.format(
                    "本批序列容量不足：base=%d, len=%d => 最大可用=%d，起始=%d，步长=%d，请求数量=%d，最高将达=%d。"
                            + "已禁止回绕/截断，请调整规则或段以保证唯一性。",
                    base, len, max, startSerial, step, qty, lastCandidate
            );
            throw new IllegalStateException(msg);
        }
    }

    /** 进制 + 固定位数 + 左侧填充；若超长则抛异常（不再截断） */
    private String formatSerial(Map<String, Object> main, long serialValue) {
        int base = Math.max(2, Math.min(36, toInt(main.get("seq_base"), 10)));
        String s = Long.toString(serialValue, base).toUpperCase();

        int len = toInt(main.get("seq_length"), 0);
        if (len <= 0) return s; // 无长度限制

        String padChar = StrUtil.emptyToDefault(str(main.get("pad_char")), "0");

        if (s.length() > len) {
            // 严格：不允许超长；容量检查应已拦截到此类情况，双重保险
            throw new IllegalStateException(String.format(
                    "序列值长度超出限制：value=%s(len=%d) > seq_length=%d (base=%d)",
                    s, s.length(), len, base
            ));
        }
        if (s.length() < len) {
            s = StrUtil.repeat(padChar, len - s.length()) + s;
        }
        return s;
    }

    /** 给定位数与进制下的最大序列数值（全部为最高位），例如 base=10,len=4 => 9999 */
    private long maxSerialForLen(int base, int len) {
        // (base^len) - 1，注意防溢出
        double pow = Math.pow(base, Math.max(0, len));
        double v = pow - 1d;
        if (v > Long.MAX_VALUE) return Long.MAX_VALUE;
        return (long) v;
    }

    // ====================== 日期来源与格式 ======================

    /** 日期来源选择：FIXED / FIELD / NOW */
    private Date pickDateBase(Map<String, Object> dateCfg,
                              Map<String, Object> materialCtx) {
        String src = str(dateCfg.get("date_source")); // FIXED/FIELD/NOW
        if ("FIXED".equalsIgnoreCase(src)) {
            String fixed = str(dateCfg.get("fixed_date"));
            try { return StrUtil.isBlank(fixed) ? null : DateUtil.parseDate(fixed); } catch (Exception ignore) {}
        }
        if ("FIELD".equalsIgnoreCase(src)) {
            String relField = StrUtil.trim(str(dateCfg.get("rel_field")));
            Date d = tryParseDate(pickFieldValue(relField, materialCtx));
            if (d != null) return d;
        }
        // 默认 NOW
        return new Date();
    }

    private String resolveDatePattern(Map<String, Object> dateCfg) {
        String custom = str(dateCfg.get("date_format_custom"));
        if (StrUtil.isNotBlank(custom)) return custom.replace("YYYY", "yyyy").replace("YY", "yy");

        String f = StrUtil.emptyToDefault(str(dateCfg.get("date_format")), "").toUpperCase();
        switch (f) {
            case "YYYYMMDD":   return "yyyyMMdd";
            case "YYYYMM":     return "yyyyMM";
            case "YYMMDD":     return "yyMMdd";
            case "YYMM":       return "yyMM";
            case "YYYY":       return "yyyy";
            case "MMDD":       return "MMdd";
            case "YYYY-MM-DD": return "yyyy-MM-dd";
            default:           return "yyyyMMdd";
        }
    }

    // ====================== 通用取值/变换 ======================

    /** 从 materialCtx 取字段值；关联对象优先取 name 其次 value */
    private Object pickFieldValue(String refField, Map<String, Object> materialCtx) {
        if (StrUtil.isBlank(refField) || materialCtx == null) return null;
        if (!materialCtx.containsKey(refField)) return null;

        Object v = materialCtx.get(refField);
        if (v instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) v;
            return m.containsKey("name") ? m.get("name") : m.get("value");
        }
        return v;
    }

    /** 大小写/长度/填充/截断（针对“变量段值”本身的规则） */
    private String applyLengthPadCutTransform(String val, Map<String, Object> cfg) {
        if (val == null) val = "";

        String transform = str(cfg.get("transform")); // UPPER/LOWER/NONE
        if ("UPPER".equalsIgnoreCase(transform)) val = val.toUpperCase();
        else if ("LOWER".equalsIgnoreCase(transform)) val = val.toLowerCase();

        int targetLen = toInt(cfg.get("length"), 0);
        if (targetLen <= 0) return val;

        String padSide = str(cfg.get("pad_side")); // LEFT/RIGHT
        String padChar = StrUtil.emptyToDefault(str(cfg.get("pad_char")), "0");

        if (val.length() < targetLen) {
            String pads = StrUtil.repeat(padChar, targetLen - val.length());
            val = "LEFT".equalsIgnoreCase(padSide) ? (pads + val) : (val + pads);
        } else if (val.length() > targetLen) {
            String cutSide = str(cfg.get("cut_side")); // LEFT/RIGHT
            val = "LEFT".equalsIgnoreCase(cutSide)
                    ? val.substring(val.length() - targetLen)
                    : val.substring(0, Math.min(targetLen, val.length()));
        }
        return val;
    }

    // ====================== 小工具 ======================

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return (o instanceof Map) ? (Map<String, Object>) o : null;
    }

    private static String str(Object o) { return (o == null) ? null : String.valueOf(o); }

    private static int toInt(Object o, int dft) {
        try { return (o == null) ? dft : Integer.parseInt(String.valueOf(o)); }
        catch (Exception e) { return dft; }
    }

    private static Date tryParseDate(Object v) {
        try { return (v == null) ? null : DateUtil.parse(String.valueOf(v)); }
        catch (Exception ignore) { return null; }
    }

    private static boolean isDateSegment(Map<String, Object> seg) {
        return seg != null && (seg.get("date_seg_ref") instanceof AssociationFormFieldVo
                ||  seg.get("date_seg_obj") instanceof Map);
    }
}
