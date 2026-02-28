package cn.iocoder.yudao.module.gis.controller;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.gis.mqtt.msg.BizMessage;
import cn.iocoder.yudao.module.gis.mqtt.msg.GisMessage;
import cn.iocoder.yudao.module.gis.utils.MqttUtils;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.dal.mysql.online.OnlineCodeMapper;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.system.api.asset.util.GeoUtils;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 *
 * @author duke
 */
@Log4j2
@RestController
public class MqttController {
	
	/**
	 * 自动注入规则：${channelName}MqttChannelAdapter
	 */
//	@Autowired
	private MqttPahoMessageDrivenChannelAdapter channel1MqttChannelAdapter;


	@Resource
	private OnlineCodeService onlineCodeService;

	@Autowired
	private OnlineCodeMapper onlineCodeMapper;
	/**
	 * 
	 * <p>
	 * 发送消息到默认channel上的topic
	 * </P>
	 * @param topic
	 * @return
	 */
	@GetMapping(value = { "/sendMessage" })
	public String sendMessage(String topic) {
		String messageContent = "测试----" + UUID.randomUUID().toString() + "----"
				+ LocalDateTime.now();
		log.info("测试信息 {} ", messageContent);
		MqttUtils.sendMessage(topic, messageContent);
		return messageContent;
	}
	
	/**
	 * 
	 * <p>
	 * 发送消息到指定的channel上的topic
	 * </P>
	 * @param topic
	 * @param channelName
	 * @return
	 */
	@GetMapping(value = { "/sendMessageByChannel" })
	public String sendMessageByChannel(String topic, String channelName) {
		String messageContent = "测试----" + UUID.randomUUID().toString() + "----"
				+ LocalDateTime.now();
		log.info("测试信息 {} ", messageContent);
		MqttUtils.sendMessage(topic, messageContent, channelName);
		return messageContent;
	}
	
	/**
	 *
	 * <p>
	 * 动态订阅主题
	 * </P>
	 * @param topic
	 * @param qos
	 * @return
	 */
	@GetMapping(value = { "/addTopic" })
	public String addTopic(String topic, Integer qos) {
		log.info("主题 ：{} qos：{}", topic, qos);
		channel1MqttChannelAdapter.addTopic(topic, qos);
		return "操作成功";
	}


	/**
	 *
	 * <p>
	 * 发送消息到默认channel上的topic
	 * </P>
	 * @return
	 */
	@PostMapping(value = { "/testInsertGeo" })
	public String testInsertGeo() {

		//String param =" select a.reid,a.longitude,a.latitude from online_table_829_his_trace a limit 100";
		String param ="select a.reid,a.longitude,a.latitude, a.time from online_table_829_his_trace a order by reid, time";
		List<Map<String, Object>> list = onlineCodeMapper.queryList(param);
		Map<String, List<Map<String, Object>>> reid = list.stream().collect(Collectors.groupingBy(e -> e.get("reid").toString()));
		reid.forEach((k,v)->{

			if(v.size()>1)
			{
				String data = v.stream().map(p -> p.get("longitude") + " " + p.get("latitude")).collect(Collectors.joining(","));
				List<Map<String, Object>> deviceVoyage = onlineCodeMapper.queryList("select device_voyage from online_table_829 where id = " + k);
				String device_voyage = deviceVoyage.get(0).get("device_voyage").toString();
				List<Map<String, Object>> datas = onlineCodeMapper.queryList("select name from online_table_830 where id = " + device_voyage);
				String name = datas.get(0).get("name").toString();


				onlineCodeMapper.updateData("UPDATE online_table_829 SET  geometry = ST_GeomFromText('LINESTRING("+data+")'),name= '"+name+"' WHERE id = "+k);

			}

		});


		return "true";
	}
}
