package com.xlingdata.plugin.diagnosis.service.python;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

@Service
@Slf4j
public class DiagnosisDispatchService {

    @Autowired
    private PythonFeatureClient pythonFeatureClient;

    /**
     * 将诊断请求转发给 Python 服务，并返回诊断结果
     *
     * @param request 包含 deviceName、features 等信息
     * @return Python 服务的诊断结果 Map
     */
    public Map<String, Object> handle(Map<String, Object> request) {
        log.info("🔁 发送诊断请求至 Python 服务 via callPythonService");

        // 使用统一方法调用（apiCode 可替换为具体常量）
        return pythonFeatureClient.callPythonService(
                PythonApiCodes.COMMON_INVOKE, // 假设这是诊断服务的 api_code
                request,
                Map.class
        );
    }
}
