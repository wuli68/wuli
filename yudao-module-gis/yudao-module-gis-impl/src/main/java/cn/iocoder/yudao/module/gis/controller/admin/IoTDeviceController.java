package cn.iocoder.yudao.module.gis.controller.admin;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;

import cn.iocoder.yudao.framework.mq.core.RedisMQTemplate;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import cn.iocoder.yudao.module.gis.service.device.DeviceDataMessage;
import cn.iocoder.yudao.module.gis.service.device.DeviceRawDataHandlerService;
import cn.iocoder.yudao.module.gis.service.factory.GisServiceFactory;
import cn.iocoder.yudao.module.gis.service.tcp.DeviceFsyDataMessage;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * @Auther: duke
 * @Date: 2023/2/17 08:52
 * @Description:
 */
@Slf4j
@RestController
@RequestMapping("/device")
@Api(tags = "device 管理")
public class IoTDeviceController {


    @Resource
    private RedisMQTemplate redisMQTemplate;
    @Resource
    private DeviceRawDataHandlerService   deviceRawDataHandlerService;


    @PostMapping(value = {"/submit/buz/data"})
     public CommonResult<String> submitBuzData(@RequestBody List<Map<String, Object>> dataMap) {
        // 打印日志
        log.info("Received data map: {}", dataMap);
        DeviceDataMessage deviceDataMessage=new DeviceDataMessage();
        deviceDataMessage.setDataList(dataMap);
        deviceDataMessage.setTenantId(TenantContextHolder.getTenantId());
        redisMQTemplate.send(deviceDataMessage);
        return CommonResult.success("Success");
    }

    @PostMapping(value = {"/submit/buz/data/innerTest"})
    public CommonResult<String> submitBuzDataInnerTest(@RequestBody Map<String, Object> dataMap) {
        // 打印日志
        log.info("Received data map: {}", dataMap);
        List dataList=new ArrayList();
        dataList.add(dataMap);
        DeviceDataMessage deviceDataMessage=new DeviceDataMessage();
        deviceDataMessage.setDataList(dataList);
        deviceDataMessage.setTenantId(TenantContextHolder.getTenantId());
        redisMQTemplate.send(deviceDataMessage);
        return CommonResult.success("Success");
    }


    @ApiOperation("上传心跳数据")
    @PostMapping("/heartbeat")
    public CommonResult<String> submitHeartbeat(@RequestBody List<Map<String, Object>> heartbeatData) {
        // 打印接收到的心跳数据
        log.info("Received heartbeat data: {}", heartbeatData);

        // 这里可以添加处理心跳数据的逻辑
        // 例如更新设备状态，检查设备健康情况等

        return CommonResult.success("Heartbeat data received successfully");
    }


}
