package com.xlingdata.plugin.diagnosis.controller;

import com.xlingdata.plugin.diagnosis.common.result.CommonResult;
import com.xlingdata.plugin.diagnosis.service.python.DiagnosisDispatchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.*;


@Slf4j
@RestController
@RequestMapping("/admin-api/diagnosis")
public class DiagnosisDispatchController {

    @Autowired
    private DiagnosisDispatchService diagnosisDispatchService;

    @PostMapping("/py/service/invoke")
    public Map<String, Object> handleDiagnosis(@RequestBody Map<String, Object> paramMap) {
        String type = (String) paramMap.get("type");
        if (type == null) {
            log.warn("❌ 缺少必要参数: type");
            return CommonResult.failure("缺少参数 type");
        }
        try {
            log.info("📡 开始调用 Python 诊断服务，type={}, 参数={}", type, paramMap);

            Map<String, Object> result = diagnosisDispatchService.handle(paramMap);

            log.info("✅ Python 服务调用成功，返回结果: {}", result);
            return CommonResult.success(result);

        } catch (Exception e) {
            log.error("❌ Python 服务调用失败，type={}, 异常信息:", type, e);
            return CommonResult.failure("调用失败: " + e.getMessage());
        }
    }

}