package cn.iocoder.yudao.module.gis.service.factory;

import cn.hutool.extra.spring.SpringUtil;
import cn.iocoder.yudao.module.gis.service.IRadioDevMsgHandlerService;
import cn.iocoder.yudao.module.gis.service.NewMsgHandlerServiceImpl;
import org.springframework.stereotype.Service;

/**
 * @Auther: duke
 * @Date: 2023/2/17 09:09
 * @Description:
 */
@Service
public class GisServiceFactory {


    public IRadioDevMsgHandlerService getRadioHandlerService(String tenant)
    {
        NewMsgHandlerServiceImpl service = SpringUtil.getBean(NewMsgHandlerServiceImpl.class);
        return service;
    }
}
