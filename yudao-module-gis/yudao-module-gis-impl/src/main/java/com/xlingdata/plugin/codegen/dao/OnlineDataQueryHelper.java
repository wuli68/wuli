package com.xlingdata.plugin.codegen.dao;



import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.AssociationFormFieldVo;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import cn.iocoder.yudao.module.lowcode.util.FormFieldUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 封装低代码平台查询逻辑（统一入口）
 */
@Component
@RequiredArgsConstructor
public class OnlineDataQueryHelper {

    private final OnlineCodeService onlineCodeService;

    /** 按 ID 查询单条记录（Map） */
    public Map<String, Object> queryById(String tableName, Long id) {
        OnlineQueryReqVO vo = new OnlineQueryReqVO();
        vo.setTableName(tableName);
        vo.setFormId(BuildSqlUtils.getFormId(tableName));

        Map<String, Object> param = new HashMap<>();
        param.put("id", id);
        vo.setQueryParamVOs(JSONUtil.toJsonStr(param));

        List<Map<String, Object>> list = onlineCodeService.getListNoFormatFull(vo);
        return (list != null && !list.isEmpty()) ? list.get(0) : null;
    }

    public Map<String, Object> queryByIdFormat(String tableName, Long id) {
        OnlineQueryReqVO vo = new OnlineQueryReqVO();
        vo.setTableName(tableName);
        vo.setFormId(BuildSqlUtils.getFormId(tableName));

        Map<String, Object> param = new HashMap<>();
        param.put("id", id);
        vo.setQueryParamVOs(JSONUtil.toJsonStr(param));

        List<Map<String, Object>> list = onlineCodeService.queryList(vo);
        return (list != null && !list.isEmpty()) ? list.get(0) : null;
    }

    /** 按条件查询列表（Map） */
    public List<Map<String, Object>> queryList(String tableName, Map<String, Object> filters) {
        OnlineQueryReqVO vo = new OnlineQueryReqVO();
        vo.setTableName(tableName);
        vo.setFormId(BuildSqlUtils.getFormId(tableName));
        vo.setQueryParamVOs(JSONUtil.toJsonStr(filters == null ? Collections.emptyMap() : filters));
        List<Map<String, Object>> list = onlineCodeService.getListNoFormatFull(vo);
        return list == null ? Collections.emptyList() : list;
    }

    /**
     * 展开一个关联字段（Map，含 value/formId）成完整对象；
     * 若不是关联、或缺 value/formId，返回 null
     */
    /**
     * 展开关联字段对象，返回其完整记录
     */
    public Map<String, Object> expandAssoc(Object assocField) {
        if (!(assocField instanceof AssociationFormFieldVo)) {
            return null;
        }

        AssociationFormFieldVo vo = (AssociationFormFieldVo) assocField;
        Long id = toLong(vo.getValue());
        if (id == null || vo.getFormId() == null) {
            return null;
        }

        String tableName = BuildSqlUtils.getTableName(vo.getFormId());
        if (tableName == null) {
            return null;
        }

        return queryById(tableName, id);
    }

    /** 依据 customer_part_info（=9021.id）加载物料上下文（整行） */
    public Map<String, Object> loadMaterialContext(Map<String, Object> req, String materialTable) {
        Object partInfoObj = req.get("customer_part_info");
        if (partInfoObj == null) {
            throw new IllegalArgumentException("缺少 customer_part_info");
        }

        Long partId = null;
        if (partInfoObj instanceof Map) {
            Object idObj = ((Map<?, ?>) partInfoObj).get("value");
            partId = toLong(idObj);
        } else if (partInfoObj instanceof Number || partInfoObj instanceof String) {
            partId = toLong(partInfoObj);
        } else {
            throw new IllegalArgumentException("customer_part_info 类型非法");
        }

        if (partId == null) {
            throw new IllegalArgumentException("customer_part_info 不能为空或无法转换为 ID");
        }

        Map<String, Object> row = queryByIdFormat(materialTable, partId);
        if (row == null || row.isEmpty()) {
            throw new IllegalStateException("未找到物料记录，ID=" + partId);
        }
        return row;
    }


    /**
     * 基于物料对象中的 code_rule 关联，装载“完整规则定义”：
     * - 主规则（9041）
     * - 段列表 segments（已在主规则中作为关联列表返回）
     * - 对每个段的 field_seg_ref / date_seg_ref 再展开为完整对象，回填到 field_seg_obj / date_seg_obj
     * 返回结构：{ "main": <主规则含已展开的segments> }
     */
    public Map<String, Object> loadRuleDef(Map<String, Object> material, String ruleMainTable) {
        if (material == null || material.isEmpty()) {
            throw new IllegalArgumentException("物料对象为空，无法装载规则");
        }
        Long ruleId = (Long)FormFieldUtils.resolveValueFromObject(material.get("code_rule"));


        // 1) 主规则
        Map<String, Object> ruleMain = queryById(ruleMainTable, ruleId);
        if (ruleMain == null || ruleMain.isEmpty()) {
            throw new IllegalStateException("未找到对应的规则，ID=" + ruleId);
        }

        // 2) 展开段列表中的关联字段
        Object segListObj = ruleMain.get("segments");
        if (segListObj instanceof List) {
            List<?> segList = (List<?>) segListObj;
            for (Object seg : segList) {
                if (!(seg instanceof Map)) continue;
                Map<String, Object> segMap = (Map<String, Object>) seg;

                // 展开变量段配置
                Map<String, Object> fieldSegObj = expandAssoc(segMap.get("field_seg_ref"));
                if (fieldSegObj != null) segMap.put("field_seg_obj", fieldSegObj);

                // 展开日期段配置
                Map<String, Object> dateSegObj = expandAssoc(segMap.get("date_seg_ref"));
                if (dateSegObj != null) segMap.put("date_seg_obj", dateSegObj);
            }
        }

        return ruleMain;
    }

    private static Long toLong(Object o) {
        if (o == null) return null;
        try { return Long.valueOf(String.valueOf(o)); } catch (Exception ignored) { return null; }
    }
}
