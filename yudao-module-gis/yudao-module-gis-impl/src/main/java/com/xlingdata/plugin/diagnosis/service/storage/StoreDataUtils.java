package com.xlingdata.plugin.diagnosis.service.storage;

import cn.iocoder.yudao.framework.dict.core.dto.DictDataRespDTO;
import cn.iocoder.yudao.framework.dict.core.util.DictFrameworkUtils;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Date;
import java.sql.Timestamp;

import static com.xlingdata.plugin.diagnosis.common.contant.DiagnosisConfig.DIAGNOSIS_SYS_ROOT_CONFIG;
import static com.xlingdata.plugin.diagnosis.common.contant.DiagnosisConfig.PROCESS_DATA_DIR_CONFIG;


@Service
public class StoreDataUtils {

    private String dataRootPath;

    public String buildFeatureValueDirPath(String deviceName, String featureName) {
        String rootPath = getDataRootPath();

        Path dirPath = Paths.get(
                rootPath,
                "features",
                deviceName,
                featureName
        );

        return dirPath.toString();
    }


    private String getDataRootPath() {
        if (dataRootPath == null) {
            DictDataRespDTO data = DictFrameworkUtils.parseDictDataFromCache(DIAGNOSIS_SYS_ROOT_CONFIG, PROCESS_DATA_DIR_CONFIG);
            dataRootPath = data.getValue();
        }
        return dataRootPath;
    }






}
