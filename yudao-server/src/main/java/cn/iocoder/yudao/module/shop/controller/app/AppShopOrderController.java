package cn.iocoder.yudao.module.shop.controller.app;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.date.DateUtils;
import cn.iocoder.yudao.module.pay.service.notify.vo.PayNotifyOrderReqVO;
import cn.iocoder.yudao.module.pay.service.notify.vo.PayRefundOrderReqVO;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import cn.iocoder.yudao.module.pay.service.order.dto.PayOrderCreateReqDTO;
import cn.iocoder.yudao.module.pay.util.PaySeqUtils;
import cn.iocoder.yudao.module.shop.controller.HttpUtil;
import cn.iocoder.yudao.module.shop.controller.app.vo.AppShopOrderCreateRespVO;
import cn.iocoder.yudao.module.shop.controller.app.vo.OpenIdJson;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;
import java.io.IOException;
import java.time.Duration;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;

@Api(tags = "用户 APP - 商城订单")
@RestController
@RequestMapping("/shop/order")
@Validated
@Slf4j
public class AppShopOrderController {

    @Resource
    private PayOrderService payOrderService;

    @PostMapping("/testCreate")
    @ApiOperation("创建商城订单")
//    @PreAuthenticated // TODO 暂时不加登陆验证，前端暂时没做好
    public CommonResult<AppShopOrderCreateRespVO> testCreate() {
        // 假装创建商城订单
        Long shopOrderId = System.currentTimeMillis();

        // 创建对应的支付订单
        PayOrderCreateReqDTO reqDTO = new PayOrderCreateReqDTO();
        reqDTO.setAppId(7L);
        reqDTO.setUserIp(getClientIP());
        reqDTO.setMerchantOrderId(PaySeqUtils.genMerchantOrderNo());
        reqDTO.setSubject("标题：" + shopOrderId);
        reqDTO.setBody("内容：" + shopOrderId);
        reqDTO.setAmount(200); // 单位：分
        reqDTO.setExpireTime(DateUtils.addTime(Duration.ofDays(1)));
        Long payOrderId = payOrderService.createPayOrder(reqDTO);

        // 拼接返回
        return success(AppShopOrderCreateRespVO.builder().id(shopOrderId)
                .payOrderId(payOrderId).build());
    }
    @PostMapping("/createChatGptOrder")
    @ApiOperation("创建ChatGpt订单")
//    @PreAuthenticated // TODO 暂时不加登陆验证，前端暂时没做好
    public CommonResult<AppShopOrderCreateRespVO> createChatGptOrder(
            @RequestBody PayOrderCreateReqDTO payOrder) {
        // 假装创建商城订单
        Long shopOrderId = System.currentTimeMillis();
        // 创建对应的支付订单
        //todo 验证的时候先写死，之后再根据应用名称设置id
        if(payOrder.getAppId() == null )
        {
            payOrder.setAppId(7L);
        }
        payOrder.setUserIp(getClientIP());
        payOrder.setMerchantOrderId(PaySeqUtils.genMerchantOrderNo());

        // 单位：分
        payOrder.setExpireTime(DateUtils.addTime(Duration.ofDays(1)));
        Long payOrderId = payOrderService.createPayOrder(payOrder);

        // 拼接返回
        return success(AppShopOrderCreateRespVO.builder().id(shopOrderId)
                .payOrderId(payOrderId).build());
    }

    @PostMapping("/pay-notify")
    @ApiOperation("支付回调")
    public CommonResult<Boolean> payNotify(@RequestBody @Valid PayNotifyOrderReqVO reqVO) {
        log.info("[payNotify][回调成功]");
        return success(true);
    }

    @PostMapping("/refund-notify")
    @ApiOperation("退款回调")
    public CommonResult<Boolean> refundNotify(@RequestBody @Valid PayRefundOrderReqVO reqVO) {
        log.info("[refundNotify][回调成功]");
        return success(true);
    }


    private String appID = "wx2e20f365cfb3baa7";
    private String appSecret = "48ff02ce7c27780c0357da1947ebfb22";

    //测试接口，获取用户openid
    @PostMapping("/user/login")
    public String userLogin(@RequestParam("code") String code) throws IOException {
        String result = "";
        try{
            result = HttpUtil.doGet(
                    "https://api.weixin.qq.com/sns/jscode2session?appid="
                            + this.appID + "&secret="
                            + this.appSecret + "&js_code="
                            + code
                            + "&grant_type=authorization_code", null);
        }
        catch (Exception e) {
            e.printStackTrace();
        }
        ObjectMapper mapper = new ObjectMapper();
        OpenIdJson openIdJson = mapper.readValue(result,OpenIdJson.class);
        System.out.println(result.toString());
        System.out.println(openIdJson.getOpenid());
        return result;
    }
}
