package cn.iocoder.yudao.module.gis.service.device;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.framework.mq.core.stream.AbstractStreamMessageListener;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.gis.service.tcp.DeviceFsyDataMessage;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.server.WebSocketServer;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import jodd.util.StringUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
@Slf4j
@Service
public class DeviceRawDataHandlerServiceImpl  extends AbstractStreamMessageListener<DeviceDataMessage> implements DeviceRawDataHandlerService {

    @Autowired
    private TenantSysConfigService tenantSysConfigService;

    @Autowired
    private OnlineCodeService onlineCodeService;

    @Override
    public void handleBuzData(List<Map<String, Object>> dataMap) {
        for (Map<String, Object> data : dataMap) {
            String deviceType = (String) data.getOrDefault("device_type","");
            if (StringUtil.isEmpty(deviceType)) {
                log.error("Bad data for device type:"+deviceType);
                continue;
            }
            // 获取配置表名称
            String configTableName = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DEVICE_TYPE_LIST_CONFIG);

            OnlineQueryReqVO onlineQueryForAppVO = new OnlineQueryReqVO();
            onlineQueryForAppVO.setTableName(configTableName);
            onlineQueryForAppVO.setFormId(BuildSqlUtils.getFormId(configTableName));

            JSONObject jsonObj = JSONUtil.createObj();
            jsonObj.set("device_type", deviceType);
            onlineQueryForAppVO.setQueryParamVOs(jsonObj.toString());

            List<Map<String, Object>> configList = onlineCodeService.queryListNoFormat(onlineQueryForAppVO);
            if(configList==null||configList.size()==0){
                log.error("no config table for data type:"+deviceType);
                continue;
            }
            Map<String, Object> configData=configList.get(0);
            String dataTableName=  (String) configData.getOrDefault("table_name","");
            Map<String, Object> deviceData = (Map<String, Object>) data.get("data");
            try {
                onlineCodeService.insertData(dataTableName, deviceData);
            } catch (Exception e) {
                log.error("Error for insert data",e);
            }
            Object isMonitor=  configData.getOrDefault("is_monitor","");
            if(isMonitor!=null){
                Boolean isSendMsg=Boolean.valueOf((String)isMonitor);
                if(isSendMsg) {
                    String deviceName=(String)data.get("name");
                    Map<String,Object> sendData=new HashMap<>();

                    sendData.put("name",deviceName);
                    sendData.put("realTimeData",data);
                    try {
                        WebSocketServer.sendInfo(sendData, null);
                    } catch (IOException e) {
                        log.error("Error for insert data",e);
                    }
                }
            }
        }
    }

    @Override
    public void handleHeartbeatData(List<Map<String, Object>> heartbeatData) {
        // 处理心跳数据的逻辑可以根据具体需求添加
        // 例如更新设备状态，检查设备健康情况等
        for (Map<String, Object> heartbeat : heartbeatData) {
            // 心跳数据处理逻辑
        }
    }

    @Override
    public void onMessage(DeviceDataMessage message) {
        TenantUtils.execute(message.getTenantId(), new Runnable() {
            @Override
            public void run() {
                try {
                    List<Map<String,Object>> dataList=message.getDataList();
                    handleBuzData(dataList);
                } catch (Exception e) {
                    log.error("Exception",e);
                }

            }
        });

    }
}
