package cn.iocoder.yudao.module.gis.service.dao;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.framework.mybatis.config.DynamicTableContextHolder;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import cn.iocoder.yudao.module.gis.dal.dataobject.BatchInsertService;
import cn.iocoder.yudao.module.gis.dal.dataobject.ManagedDeviceMapper;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceRawData;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.ManagedDevice;
import cn.iocoder.yudao.module.gis.service.GisTableConfigHelper;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.QueryParamVO;
import cn.iocoder.yudao.module.lowcode.dal.mysql.online.OnlineCodeMapper;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import com.alibaba.fastjson.support.geo.FeatureCollection;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;

import static cn.iocoder.yudao.module.gis.service.GisTableConfigHelper.TENANT_ZONE;

@Slf4j
@Component
public class DeviceBuzDataService {


    public static final String ONLINE = "1";
    @Autowired
    private OnlineCodeService onlineCodeService;
    @Resource
    private BatchInsertService  batchInsertService;

    @Resource
    private ManagedDeviceMapper managedDeviceMapper;

    private List<DeviceRawData> deviceRawDataList=new ArrayList<>();

    private Map<String,FsyLocationVO> lastRawDataMap=new HashMap<>();

    private FeatureCollection  restrictZone=null;

    @Autowired
    private GisTableConfigHelper gisTableConfigHelper;

    @Resource
    private OnlineCodeMapper onlineCodeMapper;

    @Resource
    private TenantSysConfigService tenantSysConfigService;
    @Value("${fsy.tenant-id}")
    private Long tenantId;
//    @Scheduled(cron = "0 */5 * * * ?")
//    public void runTask() {
//        // 任务执行的逻辑
//        System.out.println("定时任务执行了");
//    }
    //@PostConstruct
    private void startCheckTask(){
//       Timer timer = new Timer();
//        TimerTask task = new TimerTask() {
//            @Override
//            public void run() {
//               log.info("定时检查设备状态的任务执行了！");
//                try {
//                    executeTask();
//                } catch (Exception e) {
//                    log.error("Exception：",e);
//                }
//            }
//        };
//        // 延迟 5 秒后执行，每隔 30分钟执行一次
//        timer.schedule(task, 60000, 30*60*1000);
    }
    /**
     * 保存设备轨迹数据
     */


    public boolean processNewData(FsyLocationVO fsyLocationVO){
        DeviceRawData rawData=  DeviceRawData.fromFsyLocationVO(fsyLocationVO);
        rawData.addSystemDefaultValue(TenantContextHolder.getTenantId(),SecurityFrameworkUtils.getLoginUserId());
        deviceRawDataList.add(rawData);
        FsyLocationVO lastRawData=lastRawDataMap.get(fsyLocationVO.getBindDevId());
        if(lastRawData!=null){
            if(lastRawData.equals(fsyLocationVO)){
                log.info("the same info, dis it "+fsyLocationVO);
                return false;
            }
        };
        lastRawDataMap.put(fsyLocationVO.getBindDevId(),fsyLocationVO);
        return true;
    }

    private boolean isInRestrictZone(double lat, double lng){
        String tableName=tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_RESTRICT_ZONE_TABLE_ID);
       List<Integer> rets= onlineCodeMapper.isPointInGeoJson(tableName,lng,lat,TENANT_ZONE);
        for (Integer count : rets) {
            if(count>0){
                return true;
            }
        }
       return false;
    }

    public synchronized void batchSaveRawData(){
        log.info("save raw data success. total size= "+deviceRawDataList.size());
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_RAW_DATA));
        batchInsertService.saveBatch(deviceRawDataList);
        deviceRawDataList.clear();
        DynamicTableContextHolder.clear();
    }
    public synchronized void SaveRawData(DeviceRawData deviceRawData){
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_RAW_DATA));
        batchInsertService.save(deviceRawData);
        deviceRawDataList.clear();
        DynamicTableContextHolder.clear();
    }



    public List<Map<String, Object>> queryDevData(String devId) throws Exception {
        String tableName = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DEVICE_RAW_TERMINAL);
        if (tableName == null) {
            log.error("未找到配置表名称");
            return null;
        }
        OnlineQueryReqVO onlineQueryReqVO = new OnlineQueryReqVO();
        onlineQueryReqVO.setTableName(tableName);
        onlineQueryReqVO.setFormId(BuildSqlUtils.getFormId(tableName));

        QueryParamVO queryParamVO = new QueryParamVO();
        queryParamVO.setKey("serial_number");
        queryParamVO.setValue(devId);
        queryParamVO.setQueryType("eq");

        List<QueryParamVO> condition = new ArrayList<>();
        condition.add(queryParamVO);
        JSONArray valueListNew = JSONUtil.parseArray(condition);
        onlineQueryReqVO.setQueryParamVOs(valueListNew.toString());

        log.info("condition: " + condition);
        return onlineCodeService.queryListNoFormat(onlineQueryReqVO);
    }

    public Long addNewTerminal(FsyLocationVO devData) throws Exception {
        Map<String, Object> rawTerminalMap = new HashMap<>();
        rawTerminalMap.put("serial_number", devData.getBindDevId());
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        String formattedDate = sdf.format(new Date());
        rawTerminalMap.put("active_time", formattedDate);
        rawTerminalMap.put("bind_status", 1);
        String tableName = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DEVICE_RAW_TERMINAL);
        if (tableName == null) {
            log.error("未找到配置表名称");
            return null ;
        }
       return onlineCodeService.insertData(tableName, rawTerminalMap);
    }

    public void updateTerminalData(Map<String, Object> rawData) throws Exception {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        String formattedDate = sdf.format(new Date());
        rawData.put("last_report_time", formattedDate);
        String tableName = tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.DEVICE_RAW_TERMINAL);
        if (tableName == null) {
            log.error("未找到配置表名称");
            return  ;
        }
        onlineCodeService.updateData(tableName, rawData, false);

    }


    public ManagedDevice updateManagedDevice(FsyLocationVO fsyLocationVO, ManagedDevice curDevice, boolean isStopStatus,String gpsStatus) throws ParseException {
        log.info("set gps data:"+fsyLocationVO.toString());
        if (fsyLocationVO.getGpsStatus() != null && fsyLocationVO.getGpsStatus() == 1) {
            curDevice.setLatitude(fsyLocationVO.getLatitude());
            curDevice.setLongitude(fsyLocationVO.getLongitude());
            curDevice.setAltitude(fsyLocationVO.getAltitude());
            log.info("GPS data is valid:"+fsyLocationVO.getLatitude()+","+fsyLocationVO.getLongitude()+","+fsyLocationVO.getAltitude());
        }
        //如果上报有防拆标志，则把该状态设置成防拆；一旦防拆后，需要人工去修改状态；
//        if(fsyLocationVO.getAntiTamperSwitchStatus()!=null && fsyLocationVO.getAntiTamperSwitchStatus()==01){
//            curDevice.setTamperStatus("1");
//        }
        curDevice.setGpsStatus(gpsStatus);
        curDevice.setElectricity(fsyLocationVO.getBattery());
        Date dataCollectTime = DateUtils.parseDate(fsyLocationVO.getCreateTime(), "yyyy-MM-dd HH:mm:ss");
        curDevice.setCollectTime(dataCollectTime);
        log.info("Fsy location Collect time is:"+fsyLocationVO.getCreateTime());
        log.info("Collect time is:"+curDevice.getCollectTime());
        curDevice.setRadioRate(fsyLocationVO.getDoseValue());
        curDevice.setStopStatus(isStopStatus);
        if(!isStopStatus){
            curDevice.setStoreStatus("2");
        }
        curDevice.setTamperStatus(String.valueOf(fsyLocationVO.getAntiTamperSwitchStatus()));
        boolean isIn=isInRestrictZone(fsyLocationVO.getLatitude(),fsyLocationVO.getLongitude());
        curDevice.setAcrossProvince(String.valueOf(!isIn));
        curDevice.setUpdateTime(new Date());
        curDevice.setStatus(ONLINE);
        QueryWrapper<ManagedDevice> updateWrapper = new QueryWrapper<>();
        updateWrapper.eq("name", curDevice.getName());
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TABLE));
        managedDeviceMapper.update(curDevice,updateWrapper);
        log.info("Update managed device pos success:"+curDevice.getName());
        DynamicTableContextHolder.clear();
        return curDevice;
    }

    public ManagedDevice queryDeviceByBindDevIdManagedDevice(String devId) {
        QueryWrapper queryWrapper = new QueryWrapper<ManagedDevice>()
                .eq("bind_dev_id", devId)
                .eq("deleted", false);
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TABLE));
        ManagedDevice curDevice = managedDeviceMapper.selectOne(queryWrapper);
        DynamicTableContextHolder.clear();
        return curDevice;
    }





}
