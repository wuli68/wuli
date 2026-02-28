package com.xlingdata.plugin.codegen.controller;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import com.xlingdata.plugin.codegen.service.TraceCodeGenerateService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
@Slf4j
@RestController
@RequestMapping("/admin-api/api/code-rule")
public class CodeRuleController {

    private final TraceCodeGenerateService traceCodeGenerateService;

    public CodeRuleController(TraceCodeGenerateService traceCodeGenerateService) {
        this.traceCodeGenerateService = traceCodeGenerateService;
    }

    @PostMapping("/generate")
    public CommonResult<Map<String, Object>> generateTraceCodes(@RequestBody Map<String, Object> request) {
        try {
            Map<String, Object> serviceResult = traceCodeGenerateService.handleGenerateRequest(request);
            // 只取 codes 列表（假设 serviceResult 中有 generatedCodes）
            List<String> records = (List<String>) serviceResult.get("generatedCodes");

            Map<String, Object> data = new HashMap<>();
            data.put("records", records);
            return CommonResult.success(data);
        } catch (Exception e) {
            log.error("生成追溯码失败: {}", e.getMessage(), e);
            return CommonResult.error(500, e.getMessage());
        }
    }

}
