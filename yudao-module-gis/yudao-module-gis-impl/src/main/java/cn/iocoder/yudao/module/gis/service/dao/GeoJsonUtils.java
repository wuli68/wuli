package cn.iocoder.yudao.module.gis.service.dao;

import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.StopPoint;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.TracePoint;
import cn.iocoder.yudao.module.gis.service.dao.data.DeviceTrajectoryDO;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.serializer.SerializerFeature;
import com.alibaba.fastjson.support.geo.Feature;
import com.alibaba.fastjson.support.geo.FeatureCollection;
import com.alibaba.fastjson.support.geo.LineString;
import com.alibaba.fastjson.support.geo.Point;
import org.apache.commons.lang3.time.DateFormatUtils;

import java.text.SimpleDateFormat;
import java.util.*;

public class GeoJsonUtils {
    private static SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public static FeatureCollection convertTrackToGeoJson(String traceName,List<TracePoint> tracePoints) {
        FeatureCollection trackFeatureCollection = new FeatureCollection();
        FeatureCollection pointsCollection = new FeatureCollection();

        // 使用 SimpleDateFormat 格式化日期对象，并将其转换为字符串

        List<double[]> coordinatesList = new ArrayList<>();
        int index=0;
        for (TracePoint tracePoint : tracePoints) {
            double[] coordinates = new double[]{tracePoint.getLongitude(), tracePoint.getLatitude()};
            coordinatesList.add(coordinates);
            Point point = new Point();
            point.setCoordinates(coordinates);
            Feature feature = new Feature();
            feature.setGeometry(point);
            Map<String, String> properties = new LinkedHashMap<>();
            properties.put("序号",index+"");
            properties.put("type","trackPoint");
//            properties.put("估计速度", String.valueOf(tracePoint.getSpeed()*3600/1000)+" km/h");
            properties.put("轨迹编号",traceName);
            Date curTime=tracePoint.getTime();
            if(curTime!=null){
                properties.put("采集时间",dateFormat.format(tracePoint.getTime()));
            }else {
                properties.put("采集时间","------");
            }
            properties.put("上报时间",dateFormat.format(tracePoint.getCreateTime()));
            feature.setProperties(properties);
            pointsCollection.getFeatures().add(feature);
            index++;
        }

        double[][] coordinatesArray = new double[coordinatesList.size()][];
        coordinatesArray = coordinatesList.toArray(coordinatesArray);
        LineString lineString = new LineString();
        lineString.setCoordinates(coordinatesArray);
        Feature lineStringFeature = new Feature();
        lineStringFeature.setGeometry(lineString);
        trackFeatureCollection.getFeatures().add(lineStringFeature);
        trackFeatureCollection.getFeatures().addAll(pointsCollection.getFeatures());
        return trackFeatureCollection;
    }

    public static FeatureCollection convertStopPointsToGeoJson(String traceName,List<StopPoint> stopPoints) {
        FeatureCollection featureCollection = new FeatureCollection();
        int index=0;
        for (StopPoint stopPoint : stopPoints) {
            double[] coordinates = new double[]{stopPoint.getLongitude(), stopPoint.getLatitude()};
            Point point = new Point();
            point.setCoordinates(coordinates);
            Feature feature = new Feature();
            feature.setGeometry(point);
            Map<String, String> properties = new LinkedHashMap<>();
            properties.put("序号",index+"");
            properties.put("type","stopPoint");
            properties.put("轨迹编号",traceName);
            properties.put("开始时间",dateFormat.format(stopPoint.getStarttime()));
            properties.put("结束时间", dateFormat.format(stopPoint.getEndtime()));
            properties.put("停留时长", millisecondsToTime(stopPoint.getDuration()));
            feature.setProperties(properties);
            featureCollection.getFeatures().add(feature);
            index++;
        }
        return   featureCollection;
    }
    public static FeatureCollection convertToObject(String jsonString){
        return   JSON.parseObject(jsonString,FeatureCollection.class);
    }


    public static String   millisecondsToTime(Long ms) {
          int hours = (int) Math.floor(ms / (1000 * 60 * 60));
          Double minutes = Math.floor((ms % (1000 * 60 * 60)) / (1000 * 60));
          Double seconds = Math.floor((ms % (1000 * 60)) / 1000);
         return hours+" 小时 "+minutes+" 分 "+seconds+" 秒";
    }
    public static String convertGeoJson(DeviceTrajectoryDO deviceTrajectoryDO) {
        FeatureCollection combinedFeatureCollection = new FeatureCollection();
        if(deviceTrajectoryDO.getStopPoints().size()>0){
            FeatureCollection stopPointsFeatureCollection = convertStopPointsToGeoJson(deviceTrajectoryDO.getName(),deviceTrajectoryDO.getStopPoints());
            combinedFeatureCollection.getFeatures().addAll(stopPointsFeatureCollection.getFeatures());
        }
        if(deviceTrajectoryDO.getLocations().size()>1) {
            FeatureCollection tracePointsFeatureCollection = convertTrackToGeoJson(deviceTrajectoryDO.getName(),deviceTrajectoryDO.getLocations());
            combinedFeatureCollection.getFeatures().addAll(tracePointsFeatureCollection.getFeatures());
        }
        return JSON.toJSONString(combinedFeatureCollection, SerializerFeature.WriteNullStringAsEmpty, SerializerFeature.DisableCircularReferenceDetect);
    }
    public static String convertTrackToGeoJson(DeviceTrajectoryDO deviceTrajectoryDO) {
        List<TracePoint> tracePoints=deviceTrajectoryDO.getLocations();
        List<StopPoint> stopPoints=deviceTrajectoryDO.getStopPoints();
        FeatureCollection featureCollection = new FeatureCollection();
        List<double[]> coordinatesList = new ArrayList<>();

        for (TracePoint tracePoint : tracePoints) {
            double[] coordinates = new double[]{tracePoint.getLongitude(), tracePoint.getLatitude()};
            coordinatesList.add(coordinates);
            Point point = new Point();
            point.setCoordinates(coordinates);
            Feature feature = new Feature();
            feature.setGeometry(point);

            Map<String, String> properties = new HashMap<>();
            properties.put("speed", String.valueOf(tracePoint.getSpeed()));
            properties.put("altitude", String.valueOf(tracePoint.getAltitude()));
            feature.setProperties(properties);
            featureCollection.getFeatures().add(feature);
        }

        double[][] coordinatesArray = new double[coordinatesList.size()][];
        coordinatesArray = coordinatesList.toArray(coordinatesArray);
        LineString lineString = new LineString();
        lineString.setCoordinates(coordinatesArray);
        Feature lineStringFeature = new Feature();
        lineStringFeature.setGeometry(lineString);
        featureCollection.getFeatures().add(lineStringFeature);

        return JSON.toJSONString(featureCollection, SerializerFeature.WriteNullStringAsEmpty, SerializerFeature.DisableCircularReferenceDetect);
    }


    public static String convertToLineString(List<TracePoint> tracePoints) {
       StringBuilder datas=new StringBuilder();
        datas.append("(");
        for (TracePoint tracePoint : tracePoints) {
            datas.append(tracePoint.getLongitude()).append(" ").append(tracePoint.getLatitude()).append(",");
        }
        datas.deleteCharAt(datas.length() - 1);
        datas.append(")");
        return datas.toString();
    }
}

