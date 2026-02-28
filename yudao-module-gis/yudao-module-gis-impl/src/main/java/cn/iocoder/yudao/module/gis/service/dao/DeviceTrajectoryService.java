package cn.iocoder.yudao.module.gis.service.dao;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.framework.mybatis.config.DynamicTableContextHolder;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import cn.iocoder.yudao.module.gis.dal.dataobject.ManagedDeviceMapper;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceTrajectoryData;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.ManagedDevice;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.StopPoint;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.TracePoint;
import cn.iocoder.yudao.module.gis.dal.dataobject.TracePointMapper;
import cn.iocoder.yudao.module.gis.dal.dataobject.TrajectoryMapper;
import cn.iocoder.yudao.module.gis.dal.dataobject.StopPointMapper;
import cn.iocoder.yudao.module.gis.service.GisTableConfigHelper;
import cn.iocoder.yudao.module.gis.service.dao.data.DeviceTrajectoryDO;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.QueryParamVO;
import cn.iocoder.yudao.module.lowcode.dal.mysql.online.OnlineCodeMapper;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import cn.iocoder.yudao.module.system.dal.dataobject.tenant.TenantSysConfigDO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class DeviceTrajectoryService {

//    public static final String ONLINE_TABLE_TRACE = "online_table_1110";
    // 注入OnlineCodeService


    @Autowired
    private TenantSysConfigService tenantSysConfigService;
    @Resource
    private OnlineCodeMapper onlineCodeMapper;

    @Resource
    private TracePointMapper hisTraceMapper;

    @Resource
    private TrajectoryMapper trajectoryMapper;

    @Resource
    private StopPointMapper stopPointMapper;
    @Resource
    private ManagedDeviceMapper managedDeviceMapper;


    @Autowired
    private OnlineCodeService onlineCodeService;

    @Value("${fsy.tenant-id}")
    private Long tenantId;
    @Scheduled(cron = "0 0 1 * * ?") // 每天凌晨 1 点执行
    public void cleanupOldData() {
        // 计算 30 天前的日期
        TenantContextHolder.setTenantId(tenantId);
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TRAJECTORY_DATA));
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_YEAR, -Integer.valueOf(GisTableConfigHelper.TRACE_DATA_SAVE_PERIOD));
        Date cutoffDate = calendar.getTime();
        // 构建删除条件
        Map<String, Object> columnMap = new HashMap<>();
        columnMap.put("createdate", cutoffDate);
        trajectoryMapper.deleteByMap(columnMap);
        DynamicTableContextHolder.clear();
        log.info("Data clean task excuted.");
    }

    // 定义缓存对象
    private ConcurrentHashMap<String, DeviceTrajectoryDO> cacheTrajectoryMap = new ConcurrentHashMap<>();

    public String getTrajectoryName(String devId,Date date){
         String key = "Trace_"+ devId+"_" +DateFormatUtils.format(date, "yyyy-MM-dd") ;
        return key;
    }
    public DeviceTrajectoryDO findByDeviceIdAndDate(String devId, Date date){
        // 拼接缓存 key
        String key = getTrajectoryName(devId,new Date()) ;
        // 先从缓存获取数据
//        cacheMap.clear();
        DeviceTrajectoryDO deviceTrajectoryDO = cacheTrajectoryMap.get(key);
        if (deviceTrajectoryDO != null) {
            return deviceTrajectoryDO;
        }
            // 如果缓存中没有数据，则从数据库中查询
        deviceTrajectoryDO = findTrajectoryInDB(devId, date);
        if (deviceTrajectoryDO == null) {
            return null;
        }
        cacheTrajectoryMap.put(key, deviceTrajectoryDO);
        LocalDate localDate = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate(); // 将Date转换成LocalDate
        LocalDate yesterday = localDate.minusDays(1); // 获取前一天的LocalDate
        Date yesterdayDate = Date.from(yesterday.atStartOfDay(ZoneId.systemDefault()).toInstant()); // 将LocalDate转换成Date
        String lastKey = getTrajectoryName(devId,yesterdayDate) ;
        DeviceTrajectoryDO oldTrajectory = cacheTrajectoryMap.get(lastKey);
        if(oldTrajectory!=null){
            cacheTrajectoryMap.remove(oldTrajectory);
        }
        return deviceTrajectoryDO;
    }



    private DeviceTrajectoryDO findTrajectoryInDB(String devId, Date date) {
        // 构造查询条件
        DeviceTrajectoryData condition=new DeviceTrajectoryData();
        condition.setDeviceId(devId);
        condition.setCreatedate(new java.sql.Date(date.getTime()));
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TRAJECTORY_DATA));
        List<DeviceTrajectoryData> deviceTrajectoryList = trajectoryMapper.selectList(
                new QueryWrapper<DeviceTrajectoryData>()
                        .eq("device_id", devId)
                        .eq("createdate", new java.sql.Date(date.getTime()))
        );
        DynamicTableContextHolder.clear();

        if(deviceTrajectoryList==null||deviceTrajectoryList.size()==0){
            log.info("No trace found.");
            return null;
        }

        DeviceTrajectoryData deviceTrajectoryData= deviceTrajectoryList.get(0);
        DeviceTrajectoryDO deviceTrajectoryDO = getDeviceTrajectoryDO(deviceTrajectoryData);
        return deviceTrajectoryDO;
    }

    private DeviceTrajectoryDO findTrajectoryById(Long id) {
        // 构造查询条件
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TRAJECTORY_DATA));
        DeviceTrajectoryData deviceTrajectoryData= trajectoryMapper.selectById(id);
        DynamicTableContextHolder.clear();
        if(deviceTrajectoryData==null){
            return null;
        }
        DeviceTrajectoryDO deviceTrajectoryDO = getDeviceTrajectoryDO(deviceTrajectoryData);
        return deviceTrajectoryDO;
    }

    @NotNull
    private DeviceTrajectoryDO getDeviceTrajectoryDO(DeviceTrajectoryData deviceTrajectoryData) {
        DeviceTrajectoryDO  deviceTrajectoryDO=new DeviceTrajectoryDO(deviceTrajectoryData);
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_STOP_POINTS));
        List<StopPoint> stopPoints = stopPointMapper.selectList(
                new QueryWrapper<StopPoint>()
                        .eq("reid", deviceTrajectoryData.getId())
                        .orderByAsc("id")
        );
        DynamicTableContextHolder.clear();
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_TRACE_POINTS));
        List<TracePoint> tracePoints = hisTraceMapper.selectList(
                new QueryWrapper<TracePoint>()
                        .eq("reid", deviceTrajectoryData.getId())
                        .orderByAsc("id")
        );
        DynamicTableContextHolder.clear();

        deviceTrajectoryDO.setStopPoints(stopPoints);
        if(tracePoints.size()==1){// 轨迹数据只有一个点无法构建line,增加一个重复的
            TracePoint clonePoint=tracePoints.get(0).clone();
            tracePoints.add(clonePoint);
        }
        deviceTrajectoryDO.setLocations(tracePoints);
        return deviceTrajectoryDO;
    }

    /**
     * 保存设备轨迹数据
     */
    public void saveDeviceTrajectory(DeviceTrajectoryDO deviceTrajectory, FsyLocationVO devInfo) throws Exception {
        // 使用反射将JavaBean对象转换成Map形式的数据
        DeviceTrajectoryData trajectoryData=deviceTrajectory.convertToData();
        Long   robotUserId=SecurityFrameworkUtils.getLoginUserId();
        if(robotUserId==null){
            robotUserId=440L;
        }
        trajectoryData.addSystemDefaultValue(TenantContextHolder.getTenantId(),robotUserId);
        QueryWrapper queryWrapper= new QueryWrapper<ManagedDevice>()
                .eq("id_radioactive", deviceTrajectory.getDeviceId())
                .eq("deleted", false);
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TABLE));
         // 如果系统中不存在，则创建一个
        DynamicTableContextHolder.clear();
        trajectoryData.setAssDevice(String.valueOf(devInfo.getId()));
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TRAJECTORY_DATA));
        trajectoryMapper.insert(trajectoryData);
        DynamicTableContextHolder.clear();

        deviceTrajectory.setId(trajectoryData.getId());
        List<TracePoint> tracePoints=deviceTrajectory.getLocations();
        if(tracePoints!=null){
            DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_TRACE_POINTS));
            for (TracePoint tracePoint : tracePoints) {
                tracePoint.setReid(trajectoryData.getId().toString());
                hisTraceMapper.insert(tracePoint);
            }
            DynamicTableContextHolder.clear();
        }
    }

    public void saveStopPoint(StopPoint stopPoint){
        stopPoint.addSystemDefaultValue(TenantContextHolder.getTenantId(),SecurityFrameworkUtils.getLoginUserId());
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_STOP_POINTS));
        stopPointMapper.insert(stopPoint);
        DynamicTableContextHolder.clear();
    }

    public void updateStopPoint(StopPoint stopPoint){
        QueryWrapper<StopPoint> updateWrapper = new QueryWrapper<>();
        updateWrapper.eq("id", stopPoint.getId());
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_STOP_POINTS));
        stopPointMapper.update(stopPoint,updateWrapper);
        DynamicTableContextHolder.clear();
     }

    public void saveTracePoint(TracePoint tracePoint){
        tracePoint.addSystemDefaultValue(TenantContextHolder.getTenantId(),SecurityFrameworkUtils.getLoginUserId());
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_TRACE_POINTS));
        hisTraceMapper.insert(tracePoint);
        DynamicTableContextHolder.clear();

    }

    public void updateDeviceTrajectory(DeviceTrajectoryDO deviceTrajectory) throws Exception {
        DeviceTrajectoryData trajectoryData=deviceTrajectory.convertToData();
        trajectoryData.setUpdateTime(new Date());
        QueryWrapper<DeviceTrajectoryData> updateWrapper = new QueryWrapper<>();
        updateWrapper.eq("id", deviceTrajectory.getId());
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TRAJECTORY_DATA));
        trajectoryMapper.update(trajectoryData,updateWrapper);
        DynamicTableContextHolder.clear();
    }


//    public void updatePath() {
//        log.debug("Start a check task.");
//        // 创建一个分页对象，设置分页信息
//        TenantContextHolder.setTenantId(169L);
//        Page<DeviceTrajectoryData> page = new Page<>(1, 1000);
//
//        // 创建一个查询条件对象
//        QueryWrapper<DeviceTrajectoryData> queryWrapper = new QueryWrapper<>();
//        queryWrapper.eq("deleted", '0');
//        // 调用selectPage方法查询符合条件的对象列表
//        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TRAJECTORY_DATA));
//        IPage<DeviceTrajectoryData> trajectoryPage = trajectoryMapper.selectPage(page, queryWrapper);
//        DynamicTableContextHolder.clear();
//        // 获取符合条件的对象列表
//        List<DeviceTrajectoryData> trajectoryList = trajectoryPage.getRecords();
//        // 遍历对象列表，更新状态
//        for (DeviceTrajectoryData trajectoryData : trajectoryList) {
//            try {
//                DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_STOP_POINTS));
//                List<StopPoint> stopPoints = stopPointMapper.selectList(
//                        new QueryWrapper<StopPoint>()
//                                .eq("reid", trajectoryData.getId())
//                                .orderByAsc("id")
//                );
//                DynamicTableContextHolder.clear();
//                DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_TRACE_POINTS));
//                List<TracePoint> tracePoints = hisTraceMapper.selectList(
//                        new QueryWrapper<TracePoint>()
//                                .eq("reid", trajectoryData.getId())
//                                .orderByAsc("id")
//                );
//                DynamicTableContextHolder.clear();
//                DeviceTrajectoryDO  deviceTrajectoryDO=new DeviceTrajectoryDO(trajectoryData);
//                deviceTrajectoryDO.setStopPoints(stopPoints);
//                deviceTrajectoryDO.setLocations(tracePoints);
//                if(tracePoints.size()==1){
//                    TracePoint point=new TracePoint();
//                    point.setLatitude(tracePoints.get(0).getLatitude());
//                    point.setLongitude(tracePoints.get(0).getLongitude());
//                    deviceTrajectoryDO.getLocations().add(point);
//                }
//                updateTraceGeometry(deviceTrajectoryDO);
//            } catch (Exception e) {
//                throw new RuntimeException(e);
//            }
//
//        }
//     }

    public void updateTraceGeometry(DeviceTrajectoryDO deviceTrajectory){
        if(deviceTrajectory.getLocations().size()==1){
            TracePoint point=new TracePoint();
            point.setLatitude(deviceTrajectory.getLocations().get(0).getLatitude());
            point.setLongitude(deviceTrajectory.getLocations().get(0).getLongitude());
            deviceTrajectory.getLocations().add(point);
        }
        String geometryString=GeoJsonUtils.convertToLineString(deviceTrajectory.getLocations());
        String ONLINE_TABLE_TRACE=tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_TRACE_POINTS);
        onlineCodeMapper.updateData("UPDATE " + ONLINE_TABLE_TRACE + " SET  geometry = ST_GeomFromText('LINESTRING" +geometryString+"') WHERE id = "+deviceTrajectory.getId());
    }

    public String getTraceGeoJson(DeviceTrajectoryDO deviceTrajectory){
        String geometryString=GeoJsonUtils.convertGeoJson(deviceTrajectory);
        return geometryString;
//        onlineCodeMapper.updateData("UPDATE " + ONLINE_TABLE_TRACE + " SET  geometry = ST_GeomFromGeoJSON('" +geometryString+"') WHERE id = "+deviceTrajectory.getId());
    }




    public Map<String,Object> getTrajectoryInfo(Long reid){

        DeviceTrajectoryDO deviceTrajectoryDO= findTrajectoryById(reid);
        Map result=new HashMap();
        String geojson= getTraceGeoJson(deviceTrajectoryDO);
        result.put("geojson",geojson);
        return result;
    }


    public List<Map<String,Object>> getTraceList(Map<String,Object> formMap){
        TenantSysConfigDO configDO= tenantSysConfigService.getConfigDOByName(TenantSysConfigContents.RADIO_DEVICE_TRAJECTORY_DATA);
        String tableName=configDO.getTableName();
        if(tableName==null){
           log.error("No config table for trace data");
           return null;
        }

        TenantSysConfigDO mgrDevConfigDo= tenantSysConfigService.getConfigDOByName(TenantSysConfigContents.RADIO_DEVICE_TABLE);

        if(mgrDevConfigDo==null){
            log.error("No config table for dev data");
            return null;
        }
        String assDev2TerminalField=mgrDevConfigDo.getParams();  //配置了具体哪个字段是关联字段；
        String assTerminal2TracesField=configDO.getParams();  //配置了具体哪个字段是关联字段；
        Map<String,Object> assMap= (Map<String, Object>) formMap.get(assDev2TerminalField);

        Long devId=Long.valueOf((Integer)assMap.get("value"));

        OnlineQueryReqVO onlineQueryReqVO = new OnlineQueryReqVO();
        onlineQueryReqVO.setTableName(tableName);
        onlineQueryReqVO.setFormId(BuildSqlUtils.getFormId(tableName));

        QueryParamVO queryParamVO = new QueryParamVO();
        queryParamVO.setKey(assTerminal2TracesField);
        queryParamVO.setValue(devId);
        queryParamVO.setQueryType("eq");

        List<QueryParamVO> condition = new ArrayList<>();
        condition.add(queryParamVO);
        JSONArray valueListNew = JSONUtil.parseArray(condition);
        onlineQueryReqVO.setQueryParamVOs(valueListNew.toString());
        log.info("condition: " + condition);
        return onlineCodeService.queryList(onlineQueryReqVO);

    }

}
