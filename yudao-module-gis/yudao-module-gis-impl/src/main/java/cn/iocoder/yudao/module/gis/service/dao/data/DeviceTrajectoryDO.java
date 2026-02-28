package cn.iocoder.yudao.module.gis.service.dao.data;

import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceTrajectoryData;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.StopPoint;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.TracePoint;
import lombok.Getter;
import lombok.Setter;


import java.sql.Date;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class DeviceTrajectoryDO {
        // 设备ID
        private Long id;
        private String name;
        private String deviceId;
       private String assDevice;
        // 当日轨迹起始时间
        private Date createDate;
        private String detailAddress;
        private boolean isStopStatus;
        private boolean lastPointSpeedZero=false;
        // 轨迹
        private List<TracePoint> locations;
        // 停留点
        private List<StopPoint> stopPoints;


        public DeviceTrajectoryDO(){

        }
        public  DeviceTrajectoryDO(DeviceTrajectoryData data){
                this.id=data.getId();
                this.name=data.getName();
                this.deviceId=data.getDeviceId();
                this.createDate =data.getCreatedate();
                this.isStopStatus=Boolean.getBoolean(data.getIsStopStatus());
        }

        public DeviceTrajectoryData convertToData(){
               DeviceTrajectoryData data=new DeviceTrajectoryData();
                data.setDeviceId(this.deviceId);
                data.setIsStopStatus(String.valueOf(this.isStopStatus));
                data.setCreatedate(this.createDate);
                data.setName(this.name);
                return data;
        }

        public void addTracePoint(TracePoint point){
            if(this.locations==null){
                this.locations=new ArrayList<>();
            }
            this.locations.add(point);
        }

        public void addStopPoint(StopPoint point){
            if(this.stopPoints==null){
                this.stopPoints=new ArrayList<>();
            }
            this.stopPoints.add(point);
        }
    }
