package cn.iocoder.yudao.module.gis.service;

import cn.iocoder.yudao.framework.mybatis.config.DynamicTableContextHolder;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.ManagedDevice;
import cn.iocoder.yudao.module.gis.dal.dataobject.ManagedDeviceMapper;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.service.robottask.BackgroundTaskProcessor;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jodd.util.StringUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

@Slf4j
@Component
public class DeviceDataSubmitTask  implements BackgroundTaskProcessor {

    @Resource
    private ManagedDeviceMapper managedDeviceMapper;

    @Resource
    private RestTemplate restTemplate;
    @Resource
    @Lazy
    private TenantSysConfigService tenantSysConfigService;

    @Autowired
    private OnlineCodeService onlineCodeService;


    @Value("${fsy.national.submit.url}")
    private String nationalSubmitUrl;
        //    @Scheduled(cron = "0 0/30 * * * ?") // 每30分钟执行一次
        public void submitDeviceData() {
            log.info("Start submitting device data to server...");

            // 设置动态表上下文
            DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TABLE));
            log.info("Set dynamic table context for RADIO_DEVICE_TABLE.");

            // 分页查询设备数据
            Page<ManagedDevice> page = new Page<>(1, 1000);
            QueryWrapper<ManagedDevice> queryWrapper = new QueryWrapper<>();
            queryWrapper.eq("deleted", '0');  // 确保未删除的设备
            queryWrapper.notLike("LOWER(name)", "test%");  // 排除idRadioactive字段以'test'开头的（不区分大小写）
            List<ManagedDevice> managedDeviceList = managedDeviceMapper.selectPage(page, queryWrapper).getRecords();
            log.info("Queried managed devices, count: {}", managedDeviceList.size());

            // 获取当前时间的时间戳
            String timestamp = getCurrentTimestamp();
            log.info("Current timestamp: {}", timestamp);

            // 生成会话密钥
            String sessionKey = generateSessionKey("01", "01", timestamp);
            log.info("Generated session key: {}", sessionKey);
            // 构建提交数据
            Map<String, Object> requestData = new HashMap<>();
            requestData.put("SESSIONKEY", sessionKey);
            requestData.put("REQINFO", "01");
            requestData.put("ACTION", "01");
            requestData.put("TIMESTAMP", timestamp);
            List<Map<String, Object>> deviceDataList = buildDeviceDataList(managedDeviceList);
            requestData.put("LIST", deviceDataList);
            log.info("Constructed request data: {}", requestData);

            // 发送数据到服务器
            try {

                log.info("Sending data to server: {}", nationalSubmitUrl);
                Map<String, Object> response = restTemplate.postForObject(nationalSubmitUrl, requestData, Map.class);
                log.info("Received response from server: {}", response);
                String reportResult=handleResponse(response);

                saveReportHistory(reportResult, managedDeviceList);


            } catch (Exception e) {
                log.error("Failed to submit device data to server", e);
            }

            log.info("Finished submitting device data.");
            DynamicTableContextHolder.clear();
            log.info("Cleared dynamic table context.");
        }

    private void saveReportHistory(String reportResult, List<ManagedDevice> managedDeviceList) throws Exception {
        String tableName=tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_REPORT_RESULT);
        Map<String,Object> reportRecord=new HashMap<>();
        if(StringUtil.isEmpty(reportResult)){
            reportRecord.put("result",1);
        }else {
            reportRecord.put("result",2);
            reportRecord.put("detail",reportResult);
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        String formattedDate = sdf.format(new Date());  // 获取当前时间并格式化
        reportRecord.put("cur_time", formattedDate);
        SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd");
        String date = sdf2.format(new Date());  // 获取当前时间并格式化
        reportRecord.put("date", date);
        reportRecord.put("dev_list",buildRecordDataList(managedDeviceList));
        onlineCodeService.insertData(tableName,reportRecord);
    }


    private String getCurrentTimestamp() {
        // 返回当前时间的时间戳，格式为YYYYMMDDhhmmss
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
    }

    private String generateSessionKey(String reqInfo, String action, String timestamp) {
        // 生成会话密钥：MD5加密（REQINFO + ACTION + TIMESTAMP）
        String rawKey = reqInfo + action + timestamp;
        return DigestUtils.md5DigestAsHex(rawKey.getBytes(StandardCharsets.UTF_8));
    }

    public List<Map<String, Object>> buildRecordDataList(List<ManagedDevice> managedDeviceList) {
        List<Map<String, Object>> deviceDataList = new ArrayList<>();

        for (ManagedDevice device : managedDeviceList) {
            if (device.getCollectTime() == null) {
                log.error("Device " + device.getName() + " has no collect time, skipping.");
                continue;
            }
            Map<String, Object> deviceData = new HashMap<>();
            deviceData.put("dev_id_radioactive", device.getName());
            deviceData.put("longitude ", device.getLongitude());
            deviceData.put("latitude", device.getLatitude());
            deviceData.put("high", device.getAltitude());
            deviceData.put("dose", device.getRadioRate());
            deviceData.put("energy", device.getElectricity());
            deviceData.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(device.getCollectTime()));
            deviceDataList.add(deviceData);
        }

        return deviceDataList;
    }
    private List<Map<String, Object>> buildDeviceDataList(List<ManagedDevice> managedDeviceList) {
        List<Map<String, Object>> deviceDataList = new ArrayList<>();

        for (ManagedDevice device : managedDeviceList) {
            if (device.getCollectTime() == null) {
                log.warn("Device {} has no collect time, skipping.", device.getName());
                continue;
            }
            Map<String, Object> deviceData = new HashMap<>();
            deviceData.put("CODE", device.getName());
            deviceData.put("LONG", device.getLongitude());
            deviceData.put("LAT", device.getLatitude());
            deviceData.put("DOSEVALUE", device.getRadioRate());
            deviceData.put("BATTERY", device.getElectricity());
            deviceData.put("CREATETIME", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(device.getCollectTime()));
            deviceData.put("BAK1", "");
            deviceData.put("BAK2", "");
            deviceDataList.add(deviceData);
        }

        return deviceDataList;
    }

    private String handleResponse(Map<String, Object> response) {
        if (response == null) {
            log.error("No response from server");
            return "No response from server";
        }

        String respons = (String) response.get("RESPONS");
        String msg = (String) response.get("MSG");

        if ("0".equals(respons)) {
            log.info("Data submitted successfully: {}", msg);
            return "";
        } else {
            log.error("Failed to submit data: {}", msg);
            return msg;
            // 在失败时重新发送数据（这里可以根据实际需求实现重试机制）
        }
    }

    @Override
    public void processTask(Long tenantId, Map<String, Object> taskConfig) {
        log.info("Start Excute report event.");
        TenantUtils.execute(tenantId, new Runnable() {
                    @Override
                    public void run() {
                        submitDeviceData();
                    }
                });



    }
}