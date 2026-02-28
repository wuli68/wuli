package com.xlingdata.plugin.diagnosis.service.python;


public class PythonApiCodes {

    /**
     * 特征提取接口
     */
    public static final String COMPUTE_FEATURE = "compute_feature";

    /**
     * 状态甄别接口
     */
    public static final String EVALUATE_STATE = "evaluate_state";

    /**
     * 故障诊断接口
     */
    public static final String DIAGNOSE_FAULT = "diagnose_fault";

    public static final String COMMON_INVOKE = "common_invoke";


    private PythonApiCodes() {
        // 防止实例化
    }
}
