package cn.iocoder.yudao.module.gis.controller.admin;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.date.DateUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import cn.iocoder.yudao.module.gis.mqtt.msg.BizMessage;


import cn.iocoder.yudao.module.gis.service.DeviceDataSubmitTask;
import cn.iocoder.yudao.module.gis.service.IRadioDevMsgHandlerService;
import cn.iocoder.yudao.module.gis.service.dao.DeviceTrajectoryService;
import cn.iocoder.yudao.module.gis.service.factory.GisServiceFactory;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @Auther: duke
 * @Date: 2023/2/17 08:52
 * @Description:
 */
@Slf4j
@RestController
@RequestMapping("/gis")
@Api(tags = "GIS 管理")
public class GisController {

    @Resource
    private GisServiceFactory gisServiceFactory;

    @Resource
    private  DeviceDataSubmitTask deviceDataSubmitTask;

    @Resource
   private DeviceTrajectoryService deviceTrajectoryService;

    //    @PostMapping(value = {"/{tenant}/location"})
//    public CommonResult<Boolean> sendMessage(
//            @PathVariable("tenant") String tenant,
//            @RequestParam(value = "devType", required = false) String devType,
//            @RequestBody Map mapData) {
////        if(devType==null)
////        {
////            IMsgHandlerService gisHandlerService = gisServiceFactory.getGisHandlerService(tenant);
////
////        }
//        IMsgHandlerService gisHandlerService = gisServiceFactory.getGisHandlerService(tenant);
//        gisHandlerService.handlerMapData(mapData);
//        return CommonResult.success(true);
//    }
    @PostMapping(value = {"/fsy/locations"})
    @PreAuthorize("@ss.hasPermission('gis:location:create')")
//    @PreAuthorize("permitAll()")
    @ApiOperation("放射源轨迹上传")
    public CommonResult<Boolean> gisFysLocation(
            @Valid @RequestBody List<FsyLocationVO> locationVOs) {
        TenantContextHolder.setTenantId(169L);
        IRadioDevMsgHandlerService gisHandlerService = gisServiceFactory.getRadioHandlerService("fsy");
        gisHandlerService.handlerMsgList(locationVOs);
        return CommonResult.success(true);
    }

    @PostMapping(value = {"/dev/update/location"})
    @PreAuthorize("@ss.hasPermission('gis:location:create')")
//    @PreAuthorize("permitAll()")
    @ApiOperation("设备轨迹上传")
    public CommonResult<Boolean> updateDevLocation(
            @Valid @RequestBody FsyLocationVO locationVOs) throws Exception {
        TenantContextHolder.setTenantId(tenantId);
        IRadioDevMsgHandlerService gisHandlerService = gisServiceFactory.getRadioHandlerService("fsy");
        gisHandlerService.handleDevMsg(locationVOs);
        return CommonResult.success(true);
    }



    @Value("${fsy.tenant-id}")
    private Long tenantId;

    @PostMapping(value = {"/fsy/new/locations"})
    @PreAuthorize("@ss.hasPermission('gis:location:create')")
    @ApiOperation("放射源轨迹上传")
    public CommonResult<Boolean> uploadFysInfo(
            @Valid @RequestBody List<FsyLocationVO> locationVOs) {
        TenantContextHolder.setTenantId(tenantId);
        IRadioDevMsgHandlerService gisHandlerService = gisServiceFactory.getRadioHandlerService("fsy");
        gisHandlerService.handlerMsgList(locationVOs);
        gisHandlerService.updateGeoJson();
        return CommonResult.success(true);
    }
    /**
     *
     * GRDU-1155，
     * 放射源-设备轨迹里还有很多条轨迹的信息在2023年3月之前的，只需要保留到2023年3月之后接入真实数据后的轨迹信息。
     * @param locationVO
     * @param message
     * @return
     */
    private boolean isIgnore(FsyLocationVO locationVO, BizMessage message) {
        if(message.getTime() != null)
        {
            LocalDateTime time = DateUtils.parse(message.getTime());
            if(time.isBefore(LocalDateTime.of(2023,3,1,0,0)))
            {
                log.info("this message:{} is before 2023.03.01, ignore it", locationVO);
                return true;
            }
        }
        return false;
    }


    @GetMapping(value = {"/fsy/locations"})
    @ApiOperation("放射源轨迹获取")
    public CommonResult<Map> queryFsyGis(Long id) {
        IRadioDevMsgHandlerService gisHandlerService = gisServiceFactory.getRadioHandlerService("fsy");
        Map stopPoints = gisHandlerService.getHisData(id);
        return CommonResult.success(stopPoints);
    }

    @PostMapping(value = {"/fsy/traceList"})
    @ApiOperation("获取设备轨迹列表")
    public CommonResult<List> queryFsyTraceList(@RequestBody Map<String,Object> formValue) {
         List devTraceList = deviceTrajectoryService.getTraceList(formValue);
        return CommonResult.success(devTraceList);
    }


    @GetMapping(value = {"/fsy/test/submit"})
    @ApiOperation("放射源信息上报")
    public CommonResult<String> testSubmit() {
        deviceDataSubmitTask.submitDeviceData();
        return CommonResult.success("success");
    }

    @PostMapping(value = {"/fsy/upload/location"})
    @ApiOperation("放射源轨迹上传")
    public CommonResult<Boolean> uploadFysDevInfo(
            @Valid @RequestBody FsyLocationVO locationVO) throws Exception {
        TenantContextHolder.setTenantId(tenantId);
        IRadioDevMsgHandlerService gisHandlerService = gisServiceFactory.getRadioHandlerService("fsy");
        gisHandlerService.handleDevMsg(locationVO);
        return CommonResult.success(true);
    }
}
