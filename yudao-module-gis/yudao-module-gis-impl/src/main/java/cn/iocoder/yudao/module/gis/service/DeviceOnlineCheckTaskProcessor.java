package cn.iocoder.yudao.module.gis.service;

import cn.iocoder.yudao.framework.mybatis.config.DynamicTableContextHolder;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.gis.dal.dataobject.ManagedDeviceMapper;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.ManagedDevice;
import cn.iocoder.yudao.module.lowcode.dal.mysql.online.OnlineCodeMapper;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigContents;
import cn.iocoder.yudao.module.lowcode.service.config.TenantSysConfigService;
import cn.iocoder.yudao.module.lowcode.service.robottask.BackgroundTaskProcessor;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;
import java.util.Map;
@Slf4j
@Component("deviceOnlineCheckTaskProcessor")
public class DeviceOnlineCheckTaskProcessor implements BackgroundTaskProcessor {
    @Resource
    private OnlineCodeMapper onlineCodeMapper;

    @Resource
    private TenantSysConfigService tenantSysConfigService;
    @Resource
    private ManagedDeviceMapper managedDeviceMapper;

    @Value("${fsy.check.periods}")
    private Integer hours;
    @Override
    public void processTask(Long tenantId, Map<String, Object> taskConfig) {
        log.debug("Start a check task.");
        // 创建一个分页对象，设置分页信息
        TenantContextHolder.setTenantId(tenantId);
        Page<ManagedDevice> page = new Page<>(1, 1000);
        // 创建一个查询条件对象
        QueryWrapper<ManagedDevice> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("deleted", '0');
        // 调用selectPage方法查询符合条件的对象列表
        DynamicTableContextHolder.set(tenantSysConfigService.getConfigTableByName(TenantSysConfigContents.RADIO_DEVICE_TABLE));
        IPage<ManagedDevice> managedDevicePage = managedDeviceMapper.selectPage(page, queryWrapper);
        // 获取符合条件的对象列表
        List<ManagedDevice> managedDeviceList = managedDevicePage.getRecords();
        // 遍历对象列表，更新状态
        log.info("The device size is:"+managedDeviceList.size());
        int offLineCount=0;
        int onlineCount=0;
        for (ManagedDevice managedDevice : managedDeviceList) {
            // 更新状态
            log.debug("managed:",managedDevice.toString());
            Date updateTime=managedDevice.getUpdateTime();
            if(updateTime==null){
                managedDevice.setStatus("2");
                log.info(" device"+ managedDevice.getName()+" collectTime is null.");
                offLineCount++;
                continue;
            }
            if(System.currentTimeMillis()-updateTime.getTime()>1000*60*60*hours){
                managedDevice.setStatus("2");
                offLineCount++;
                log.info(" device code "+managedDevice.getName()+" is disconnected.");
            }else {
                managedDevice.setStatus("1");
                log.info(" device code "+managedDevice.getName()+" is online.");
                onlineCount++;
            }
            // 调用Mapper的updateById方法更新对象
            QueryWrapper<ManagedDevice> updateWrapper = new QueryWrapper<>();
            updateWrapper.eq("id", managedDevice.getId());
            managedDeviceMapper.update(managedDevice,updateWrapper);
        }
        log.info("finish task running, offline, online: "+offLineCount+" ,"+onlineCount);
        DynamicTableContextHolder.clear();
    }


}
