package cn.iocoder.yudao.module.gis.service;

import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.util.HashMap;
import java.util.Map;

@Service
public class GisTableConfigHelper {

    public static String DEVICE_RAW_DATA="online_table_1111";
    public static String DEVICE_TRAJECTORY_DATA="online_table_1110";
    public static String MANAGED_DEVICE="online_table_910";
    public static String STOP_POINTS="online_table_1110_fd_stop_points";
    public static String TRACE_POINTS="online_table_1110_his_trace";
    public static String RESTRICT_ZONE_TABLE_ID="online_table_1153";
    public static String TENANT_ZONE="甘肃省边界";

    public static String TRACE_DATA_SAVE_PERIOD="30";

    private Map<String,String> tenantTableMap=new HashMap<>();

    @PostConstruct
    public void initTableConfig(){
        tenantTableMap.put(DEVICE_RAW_DATA,"online_table_1111");
        tenantTableMap.put(DEVICE_TRAJECTORY_DATA,"online_table_1110");
        tenantTableMap.put(MANAGED_DEVICE,"online_table_910");
        tenantTableMap.put(STOP_POINTS,"online_table_1110_fd_stop_points");
        tenantTableMap.put(TRACE_POINTS,"online_table_1110_his_trace");
        tenantTableMap.put(RESTRICT_ZONE_TABLE_ID,"online_table_1153");
        tenantTableMap.put(TRACE_DATA_SAVE_PERIOD,"30");
    }

//    public String getTableName(String buzObjectName){
//        return tenantTableMap.get(buzObjectName);
//    }

}
