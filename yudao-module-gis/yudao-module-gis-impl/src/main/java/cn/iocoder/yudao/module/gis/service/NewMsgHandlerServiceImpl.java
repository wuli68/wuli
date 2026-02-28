package cn.iocoder.yudao.module.gis.service;



import cn.iocoder.yudao.framework.mq.core.stream.AbstractStreamMessageListener;
import cn.iocoder.yudao.framework.mybatis.config.DynamicTableContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import cn.iocoder.yudao.module.gis.dal.dataobject.BatchInsertService;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceRawData;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.ManagedDevice;
import cn.iocoder.yudao.module.gis.mqtt.msg.BizMessage;
import cn.iocoder.yudao.module.gis.service.dao.*;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.StopPoint;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.TracePoint;
import cn.iocoder.yudao.module.gis.service.dao.data.DeviceTrajectoryDO;
import cn.iocoder.yudao.module.gis.service.tcp.DeviceFsyDataMessage;
import cn.iocoder.yudao.module.lowcode.server.WebSocketServer;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * @Auther: duke
 * @Date: 2023/2/10 08:59
 * @Description:
 */
@Slf4j
@Service
public  class NewMsgHandlerServiceImpl  extends AbstractStreamMessageListener<DeviceFsyDataMessage> implements IRadioDevMsgHandlerService{


    @Resource
    private DeviceBuzDataService deviceBuzDataService;
    @Resource
    private DeviceTrajectoryService deviceTrajectoryService;
    @Resource
    private TenantSysConfigService tenantSysConfigService;

    @Resource
    private BatchInsertService batchInsertService;

    @Value("${fsy.tenant-id}")
    private Long tenantId;

    @Override
    public void handlerMsg(String jsonMsg) {


    }

    @Override
    public void initBizData() {

    }




    @Override
    public void handlerBizMsg(BizMessage bizMessage) {

    }



    @Override
    public void handlerMapData(Map mapData) {

    }

    private void sendMsgToWebSocket(ManagedDevice managedDevice){
        try {
             String tableName=tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TABLE);
             String tableId=  BuildSqlUtils.getFormId(tableName);
             Map<String,Object> sendData=new HashMap<>();
             String devciceName=managedDevice.getName();
             if(StringUtils.isEmpty(devciceName)){
                 devciceName=tableId+"_"+managedDevice.getId();
                  managedDevice.setDeviceIdentifier(devciceName);
             }
            sendData.put("name",devciceName);
            sendData.put("realTimeData",managedDevice);
            WebSocketServer.sendInfo(sendData, tableId);
        }catch (Exception e) {
            log.error("webSocket出错！", e.getMessage());
        }
    }

    @Override
    public synchronized void handlerMsgList(List<FsyLocationVO> locationVOs) {
//        deviceTrajectoryService.updatePath();
        int totals=locationVOs.size();
        log.info("Raw data comes, total size:"+totals);
        for (FsyLocationVO locationVO : locationVOs) {
            try {
                if(deviceBuzDataService.processNewData(locationVO)){
//                    ManagedDevice oldDeviceData =deviceBuzDataService.queryDeviceByBindDevIdManagedDevice(locationVO.getBindDevId());
//                    if(oldDeviceData!=null){
//                        //GPS 数据有效，才更新GPS位置
//                        boolean isStopStatus=true;
//                         GpsStatus status = checkGpsData(locationVO);
//                        if(status== GpsStatus.LOCATED){
//                            isStopStatus= processTrajectory(locationVO).isStopStatus();
//                        }
//                        ManagedDevice curDevice=deviceBuzDataService.updateManagedDevice(locationVO,oldDeviceData,isStopStatus,String.valueOf(status.ordinal()));
//                        sendMsgToWebSocket(curDevice);
//                    }else {
//                        log.error("Not bind location device with a radio device :"+ locationVO.getBindDevId());
//                    }
                 }
            } catch (Exception e) {
                log.error("处理位置信息出错{}",locationVO,e);
            }
        }
        deviceBuzDataService.batchSaveRawData();
    }

    enum GpsStatus {
        NOTLocated,  // GPS未定位
        LOCATED  // GPS定位成功
    }

    // 定义一个方法来检查GPS数据是否合法，并返回相应的状态
    public GpsStatus checkGpsData(FsyLocationVO devData) {
        if (devData.getLatitude() == 0 || devData.getLongitude() == 0) {
            log.error("Bad gps data for device with ID: " + devData.getBindDevId());
            return GpsStatus.NOTLocated;
        } else if (!isValidGpsData(devData.getLatitude(), devData.getLongitude())) {
            log.warn("GPS data is not valid for device with ID: " + devData.getBindDevId());
            return GpsStatus.NOTLocated;
        }
        // 如果GPS数据合法，返回定位状态
        return GpsStatus.LOCATED;
    }

    // 假设我们有一个辅助方法来验证GPS数据的有效性
    private boolean isValidGpsData(double latitude, double longitude) {
        // 这里可以添加逻辑来验证GPS数据是否在合理的范围内
        // 例如，检查纬度是否在-90到90之间，经度是否在-180到180之间
        return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180;
    }


    public  void handleDevMsg(FsyLocationVO devData) throws Exception {
        saveRawData(devData);
        log.info("save data success.");
        String serialNumber=devData.getBindDevId();
        if (StringUtils.isEmpty(serialNumber)) {
            log.error("No serial number :"+devData);
            return;
        }
        List<Map<String, Object>> dataList = deviceBuzDataService.queryDevData(serialNumber);
        Long devId= null;
        if (dataList == null || dataList.isEmpty()) {
            devId=  deviceBuzDataService.addNewTerminal(devData);
            log.info("Add a new dev");
        } else {
            dataList.get(0).put("tamper_status",devData.getAntiTamperSwitchStatus());
            dataList.get(0).put("dose_value",devData.getDoseValue());
            dataList.get(0).put("battery",devData.getBattery());
            dataList.get(0).put("latitude",devData.getLatitude());
            dataList.get(0).put("longitude",devData.getLongitude());
            dataList.get(0).put("altitude",devData.getAltitude());
            log.info("The dose_value is "+devData.getDoseValue());
            deviceBuzDataService.updateTerminalData(dataList.get(0));
            devId=(Long)dataList.get(0).get("id");
            log.info("Update dev information:"+devId);
        }
        log.info("Dev id is :"+devId);
        devData.setId(devId);
        boolean isStopStatus=true;
        GpsStatus status = checkGpsData(devData);
        if(status== GpsStatus.LOCATED){
            isStopStatus= processTrajectory(devData).isStopStatus();
        }else{
            log.info("No valid GPS  data ");
            devData.setGpsStatus(0);
        }
        // 发送消息到监听界面,如何这个设备有绑定对象
        ManagedDevice oldDeviceData =deviceBuzDataService.queryDeviceByBindDevIdManagedDevice(devData.getBindDevId());
        if(oldDeviceData!=null){
            //GPS 数据有效，才更新GPS位置
            log.info("Find the managed device:"+oldDeviceData.getName()+" for :"+devData.getBindDevId());
            ManagedDevice curDevice=deviceBuzDataService.updateManagedDevice(devData,oldDeviceData,isStopStatus,String.valueOf(status.ordinal()));
            sendMsgToWebSocket(curDevice);
        }else {
            log.info("Can not find a managed device for: "+devData.getBindDevId());
        }
    }





    private void saveRawData(FsyLocationVO devData) {
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_RAW_DATA));
        DeviceRawData rawData=  DeviceRawData.fromFsyLocationVO(devData);
        batchInsertService.save(rawData);
        DynamicTableContextHolder.clear();
    }

    private boolean isIgnore(FsyLocationVO locationVO) {
        if(locationVO.getCreateTime() != null)
        {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            LocalDateTime dateTime = LocalDateTime.parse(locationVO.getCreateTime(), formatter);
            if(dateTime.isBefore(LocalDateTime.of(2023,3,1,0,0)))
            {
                log.info("this message:{} is before 2023.03.01, ignore it", locationVO);
                return true;
            }
        }
        return false;
    }


    @Override
    public void updateGeoJson() {

    }

    @Override
    public Map getHisData(Long id) {
        return deviceTrajectoryService.getTrajectoryInfo(id);
    }

    private static final double STOP_POINT_THRESHOLD = 10;
    // 解析设备上报的消息，并生成轨迹对象
    public DeviceTrajectoryDO processTrajectory(FsyLocationVO fsyLocationVO) throws Exception {
        // 解析上报数据，获取设备ID、位置信息、业务属性等
        Date dataReportTime = new Date();
        Date dataCollectTime = DateUtils.parseDate(fsyLocationVO.getCreateTime(), "yyyy-MM-dd HH:mm:ss");
        // 查找是否存在该设备当天的轨迹对象，如果不存在则创建
        DeviceTrajectoryDO curDeviceTrajectory = deviceTrajectoryService.findByDeviceIdAndDate(fsyLocationVO.getBindDevId(),dataReportTime);
        if (curDeviceTrajectory == null) {
            log.info("Create A new Trace"+fsyLocationVO.getBindDevId()+"--"+dataReportTime);
            curDeviceTrajectory = createDeviceTrajectoryDO(fsyLocationVO, dataReportTime);
            deviceTrajectoryService.saveDeviceTrajectory(curDeviceTrajectory,fsyLocationVO);
            TracePoint location = createLocation(curDeviceTrajectory.getId().toString(),fsyLocationVO, dataCollectTime);
            deviceTrajectoryService.saveTracePoint(location);
            curDeviceTrajectory.addTracePoint(location);
            // 更新轨迹点的  Geometry
            deviceTrajectoryService.updateTraceGeometry(curDeviceTrajectory);
            return curDeviceTrajectory;
        }
        // 判断当前位置是否为停留点，如果是则添加到停留点列表中，否则添加到位置列表中
        Double moveSpeed=calSpeed(curDeviceTrajectory, fsyLocationVO.getLatitude(), fsyLocationVO.getLongitude(),dataCollectTime);
        if (moveSpeed==0) {
            // 如果当前是停留状态，就只更新最后一个停留状态的停留的时间，如果不是停留状态，则新增加一个停留点
            if(curDeviceTrajectory.isStopStatus()){
                StopPoint lastStopPoint= curDeviceTrajectory.getStopPoints().get(curDeviceTrajectory.getStopPoints().size()-1);
                lastStopPoint.setEndtime(dataCollectTime);
                lastStopPoint.setDuration(dataCollectTime.getTime()-lastStopPoint.getStarttime().getTime());
                deviceTrajectoryService.updateStopPoint(lastStopPoint);
                log.debug("this is a stop point continue "+fsyLocationVO.getBindDevId());
            }else{
                StopPoint stopPoint = createStopPoint(curDeviceTrajectory,fsyLocationVO, dataCollectTime);
                if(stopPoint!=null){
                    deviceTrajectoryService.saveStopPoint(stopPoint);
                    curDeviceTrajectory.addStopPoint(stopPoint);
                    curDeviceTrajectory.setStopStatus(true);
                    //将该点添加到轨迹中
                    log.debug("this is a stop point  "+fsyLocationVO.getBindDevId());
                }else {
                    log.error("report the same pos data.");
                }

            }

        } else {
            TracePoint location = createLocation(curDeviceTrajectory.getId().toString(),fsyLocationVO, dataCollectTime);
            //保存数据库
            location.setSpeed(moveSpeed);
            deviceTrajectoryService.saveTracePoint(location);
            curDeviceTrajectory.setStopStatus(false);
            curDeviceTrajectory.addTracePoint(location);
            //兼容以前逻辑，后续应该修改，实现全部GeoJson
            deviceTrajectoryService.updateTraceGeometry(curDeviceTrajectory);
            //更新缓存
            log.debug("this is a move point  "+fsyLocationVO.getBindDevId());
        }
        // 保存轨迹对象到数据库中
        deviceTrajectoryService.updateDeviceTrajectory(curDeviceTrajectory);
        return curDeviceTrajectory;

    }

    @NotNull
    private StopPoint createStopPoint(DeviceTrajectoryDO deviceTrajectoryDO,FsyLocationVO fsyLocationVO, Date dataCollectTime) {
        StopPoint stopPoint = new  StopPoint();
        stopPoint.setReid(String.valueOf(deviceTrajectoryDO.getId()));
        stopPoint.setLatitude(fsyLocationVO.getLatitude());
        stopPoint.setLongitude(fsyLocationVO.getLongitude());
        //设置上一个上报点为停留起始点
        TracePoint tracePoint=deviceTrajectoryDO.getLocations().get(deviceTrajectoryDO.getLocations().size()-1);
        if(tracePoint.getTime().equals(dataCollectTime)){
            return null;
        }
        stopPoint.setStarttime(tracePoint.getTime());
        stopPoint.setEndtime(dataCollectTime);
        stopPoint.setDuration(dataCollectTime.getTime()-stopPoint.getStarttime().getTime());
        return stopPoint;
    }

    @NotNull
    private TracePoint createLocation(String reid,FsyLocationVO fsyLocationVO, Date dataCollectTime) {
        TracePoint location = new TracePoint();
        location.setReid(reid);
        location.setLatitude(fsyLocationVO.getLatitude());
        location.setLongitude(fsyLocationVO.getLongitude());
        location.setTime(dataCollectTime);
        location.setSpeed(0.0);
        return location;
    }

    @NotNull
    private DeviceTrajectoryDO createDeviceTrajectoryDO(FsyLocationVO fsyLocationVO, Date dataCollectTime) {
        DeviceTrajectoryDO curDeviceTrajectory;
        curDeviceTrajectory = new DeviceTrajectoryDO();
        curDeviceTrajectory.setAssDevice(String.valueOf(fsyLocationVO.getId()));
        curDeviceTrajectory.setDeviceId(fsyLocationVO.getBindDevId());
        curDeviceTrajectory.setCreateDate(new java.sql.Date(dataCollectTime.getTime()));
        curDeviceTrajectory.setName(deviceTrajectoryService.getTrajectoryName(fsyLocationVO.getBindDevId(),new Date()));
        curDeviceTrajectory.setStopStatus(true);
        curDeviceTrajectory.setLocations(new ArrayList<>());
        curDeviceTrajectory.setStopPoints(new ArrayList<>());
        return curDeviceTrajectory;
    }

    // 判断当前位置是否为停留点


    private Double calSpeed(DeviceTrajectoryDO deviceTrajectory,Double latitude,Double longitude,Date collectTime) {

        TracePoint lastLocation = getLastLocation(deviceTrajectory);
        if (lastLocation == null) {
            // 如果当前没有位置信息，则认为是运动状态
            return 0.0;
        }

        // 计算当前位置和最近一次位置的距离
        double distance = calculateDistance(latitude, longitude, lastLocation.getLatitude(), lastLocation.getLongitude());
        log.debug("distance is :",distance);
        if (distance < STOP_POINT_THRESHOLD) {
            // 如果距离小于阈值，则认为是停留状态
//            Long duringTime=(collectTime.getTime()-lastLocation.getTime().getTime())/1000;
//            if(duringTime>30){   //大于30S的时间间隔，才判断成为停留点；
                return 0.0;
//            }
//            return 1D;
        } else {
            // 否则是运动状态
            Long duringTime=(collectTime.getTime()-lastLocation.getTime().getTime())/1000;
            if(duringTime<=0){
                return 0.0;
            }
            return distance/duringTime;
        }
    }
    // 获取轨迹的名称，名称为时间加设备编码


    // 计算两点之间的距离
    private double calculateDistance(double lat1, double lng1, double lat2, double lng2) {

        double radLat1 = Math.toRadians(lat1);
        double radLat2 = Math.toRadians(lat2);
        double a = radLat1 - radLat2;
        double b = Math.toRadians(lng1) - Math.toRadians(lng2);
        double s = 2 * Math.asin(Math.sqrt(Math.pow(Math.sin(a / 2), 2) + Math.cos(radLat1) * Math.cos(radLat2) * Math.pow(Math.sin(b / 2), 2)));
        s = s * 6378137.0;// 地球半径
        s = Math.round(s * 10000) / 10000;
        return s;
    }

    // 获取轨迹对象中最后一次的位置信息
    private  TracePoint getLastLocation(DeviceTrajectoryDO deviceTrajectory) {
        List<TracePoint> locations = deviceTrajectory.getLocations();
        if (locations==null||locations.isEmpty()) {
            return null;
        } else {
            return locations.get(locations.size() - 1);
        }
    }

    @Override
    public void onMessage(DeviceFsyDataMessage message) {
            TenantUtils.execute(tenantId, new Runnable() {
                @Override
                public void run() {
                    try {
                    handleDevMsg(message.getFsyLocationVO());
                    } catch (Exception e) {
                        log.error("Exception",e);
                    }

                }
            });

    }
}
