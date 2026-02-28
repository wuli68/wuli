package cn.iocoder.yudao.module.gis.service.simulation;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import cn.iocoder.yudao.module.gis.service.IRadioDevMsgHandlerService;
import cn.iocoder.yudao.module.gis.service.factory.GisServiceFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

@Service
public class LocationServiceSimulation {
    @Resource
    IRadioDevMsgHandlerService devMsgHandlerService;
    @Value("${fsy.tenant-id}")
    private Long tenantId;

    @PostConstruct
    public void init() {
        // 在构造函数完成后启动定时器
//        startLocationSimulator();
    }

    private void startLocationSimulator() {
        Timer timer = new Timer();
        timer.schedule(new TimerTask() {
            @Override
            public void run() {

                // 模拟位置信息更新
                List<FsyLocationVO> locationList = generateNextLocation();
                // 调用处理方法
                handlerMsgList(locationList);
            }
        }, 30000, 10000); // 初始延迟为0，每30秒执行一次
    }

    private void handlerMsgList(List<FsyLocationVO> msgList) {
        if(devMsgHandlerService!=null){
            TenantContextHolder.setTenantId(tenantId);
            devMsgHandlerService.handlerMsgList(msgList);
            devMsgHandlerService.updateGeoJson();
        }

    }

    private double lastAngle=0;
    private List<FsyLocationVO> generateNextLocation() {
        List<FsyLocationVO> locationVOS=new ArrayList<>();
        // 如果上一个点为null，则初始化为默认位置
        // 模拟一个设备在圆形轨迹上移动
        double centerX = 32.444; // 圆心的纬度
        double centerY = 103.670519; // 圆心的经度
        double radius = 0.02; // 圆的半径

        // 递增角度
        double angleIncrement = 0; // 调整递增角度的大小

        // 计算在圆上的位置
        double angle = lastAngle + angleIncrement;
        double x = centerX + radius * Math.cos(angle);
        double y = centerY + radius * Math.sin(angle);

        // 更新角度信息
        lastAngle=angle;

        // 模拟小范围纬度和经度的变化
//        x += getRandomDouble(-0.005, 0.005);
//        y += getRandomDouble(-0.005, 0.005);

        // 创建位置对象
        FsyLocationVO locationVO = new FsyLocationVO();
        locationVO.setBindDevId("BQ093054");
        locationVO.setLatitude(x);
        locationVO.setLongitude(y);
        locationVO.setDoseValue(getRandomDouble(0.1, 1.0));
        locationVO.setBattery(getRandomDouble(20.0, 100.0));
        locationVO.setCreateTime(getCurrentTime());
        locationVOS.add(locationVO);
        return locationVOS;
    }

    // 辅助方法：生成指定范围内的随机浮点数
    private double getRandomDouble(double min, double max) {
        return min + Math.random() * (max - min);
    }





    private String getCurrentTime() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        return sdf.format(new Date());
    }
}