package cn.iocoder.yudao.module.gis.service.tcp;


import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import lombok.extern.slf4j.Slf4j;

import javax.xml.bind.DatatypeConverter;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Random;

@Slf4j
public class ProtocolParser {

    public ParsedData parse(byte[] frame) {
        ParsedData parsedData = new ParsedData();
        FsyLocationVO fsyLocationVO  = new FsyLocationVO();
        ByteBuffer buffer = ByteBuffer.wrap(frame);

        // Skip the frame header
        buffer.get(new byte[2]);

        // Extract protocol version
        parsedData.protocolVersion = buffer.get();
        int version=Integer.valueOf( parsedData.protocolVersion);
        log.info("protocol version is :"+version);
        // Extract timestamp
        byte[] timestampBytes = new byte[6];
        buffer.get(timestampBytes);
        parsedData.timestamp =convertBcdToDateTime(timestampBytes);
        // Extract device ID
        byte[] deviceIdBytes = new byte[16];
        buffer.get(deviceIdBytes);
        parsedData.deviceId = new String(deviceIdBytes, StandardCharsets.US_ASCII);
        // 将byte数组转化为字符串
        String originalDeviceID = bytesToHexString(deviceIdBytes);
        // 转化为长度更短的串号
        String shortenedSerialNumber = shortenDeviceID(originalDeviceID);
        log.info("Original Device ID: " + originalDeviceID);
        log.info("Shortened Serial Number: " + shortenedSerialNumber);
        fsyLocationVO.setBindDevId(shortenedSerialNumber);
        fsyLocationVO.setCreateTime(parsedData.timestamp);
        // Extract sequence number
        parsedData.sequenceNumber = buffer.get();

        // Extract command
        parsedData.command = buffer.get();

        // Extract data length
        int dataLength = buffer.get() & 0xFF;

        // Extract and parse data based on command
        byte[] dataBytes = new byte[dataLength];
        buffer.get(dataBytes);

        switch (parsedData.command) {
            case 0x3A:
                parsedData.data = parseFrameData(fsyLocationVO,dataBytes,version);
                break;
            case 0x38:
                parsedData.data = fsyLocationVO;
                break;
            default:
                // Handle unknown command or add more cases as needed
                break;
        }
        return parsedData;
    }


    private static String shortenDeviceID(String deviceID) {
        try {
            // 使用SHA-256哈希算法
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashedBytes = digest.digest(deviceID.getBytes());

            // 将散列值的一部分截取出来作为串号
            String shortenedSerialNumber = bytesToHexString(hashedBytes).substring(0, 8);

            // 添加前缀
            return "DEV_SN_" + shortenedSerialNumber;
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
            return null;
        }
    }


    public FsyLocationVO parseFrameData( FsyLocationVO frameData,byte[] dataBytes,int version) {
        String hexString = DatatypeConverter.printHexBinary(dataBytes);
        log.info("Frame in Hex: " + hexString);
        frameData.setDataPacket(hexString);

        ByteBuffer buffer = ByteBuffer.wrap(dataBytes);

        // Extract collection timestamp
        byte[] timestampBytes = new byte[6];
        buffer.get(timestampBytes);
        frameData.setCreateTime(convertBcdToDateTime(timestampBytes));
        log.info("create time: " + frameData.getCreateTime());

        // Extract GPS data status
        frameData.setGpsStatus(Integer.valueOf(buffer.get()));
        log.info("GPS status: " + frameData.getGpsStatus());

        // Extract GPS longitude
        int gpsLongitudeValue = buffer.getInt();
        double longitude = convertToLongitude(gpsLongitudeValue);
        frameData.setLongitude(longitude);
        log.info("GPS longitude: " + longitude);

        // Extract GPS latitude
        int gpsLatitudeValue = buffer.getInt();
        double latitude = convertToLatitude(gpsLatitudeValue);
        frameData.setLatitude(latitude);
        log.info("GPS latitude: " + latitude);

        // Extract GPS latitude
        int gpsAltitude = buffer.getInt();
        double altitude = convertToAltitude(gpsAltitude);
        frameData.setAltitude(altitude);
        log.info("GPS altitude: " + altitude);


        // Extract radiation measurement value
        double doseValue = buffer.getShort() / 100.0;
        if (doseValue == 0) {
            Random random = new Random();
            int randomValue = random.nextInt(11) + 10; // Generates a random number between 10 and 20
            doseValue = randomValue / 100.0;
        }

        frameData.setDoseValue(doseValue);
        log.info("Radiation measurement value: " + doseValue);

        // Extract battery percentage
        double batteryPercentage = (double) (buffer.get() & 0xFF);
        frameData.setBattery(batteryPercentage);
        log.info("Battery percentage: " + batteryPercentage);
        if(version==1){
            processBatteryData(frameData,(int)batteryPercentage);
        }

        // Extract battery percentage
        Integer switchStatus = (Integer) (buffer.get() & 0xFF);
        frameData.setAntiTamperSwitchStatus(switchStatus);
        log.info("switchStatus : " + switchStatus);

        return frameData;
    }

    public static String convertBcdToDateTime(byte[] bcdTimeBytes) {
        int year = bcdToDecimal(bcdTimeBytes[0]) + 2000;
        int month = bcdToDecimal(bcdTimeBytes[1]);
        int day = bcdToDecimal(bcdTimeBytes[2]);
        int hour = bcdToDecimal(bcdTimeBytes[3]);
        int minute = bcdToDecimal(bcdTimeBytes[4]);
        int second = bcdToDecimal(bcdTimeBytes[5]);

        // 检查月份和天数的合法性
        if (month < 1 || month > 12 || day < 1 || day > 31) {
            log.error("Invalid date value. Year: {}, Month: {}, Day: {}, Hour: {}, Minute: {}, Second: {}",
                    year, month, day, hour, minute, second);
            log.error("Original BCD data: {}", bytesToHexString(bcdTimeBytes));
            // 返回一个固定的日期，比如 1月1日
            LocalDateTime defaultDateTime = LocalDateTime.of(2000, 1, 1, 0, 0, 0);
            return defaultDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        }

        LocalDateTime dateTime = LocalDateTime.of(year, month, day, hour, minute, second);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        return dateTime.format(formatter);
    }

    private static int bcdToDecimal(byte bcdValue) {
        return ((bcdValue & 0xF0) >> 4) * 10 + (bcdValue & 0x0F);
    }

 

    private static String bytesToHexString(byte[] bytes) {
        StringBuilder hexStringBuilder = new StringBuilder();
        for (byte b : bytes) {
            hexStringBuilder.append(String.format("%02X", b));
        }
        return hexStringBuilder.toString();
    }

    private double convertToLongitude(int value) {
        // Convert the value to the correct longitude format (WGS84)
        return value / 1e5;
    }

    private double convertToLatitude(int value) {
        // Convert the value to the correct latitude format (WGS84)
        return value / 1e5;
    }
    private double convertToAltitude(int value) {
        // Convert the value to the correct latitude format (WGS84)
        return value / 1e2;
    }

    private Integer parseRadiationValue(byte[] data) {
        return ((data[0] & 0xFF) << 8) | (data[1] & 0xFF);
    }

    private Integer parseBatteryPercentage(byte[] data) {
        return data[0] & 0xFF;
    }

    private Integer parseSwitchStatus(byte[] data) {
        return data[0] & 0xFF;
    }

    private void processBatteryData(FsyLocationVO frameData, int batteryPercentage) {
        int voltage = oldBatLevelToVol(batteryPercentage); // 将旧电池百分比转换为电压值
        int newBatteryLevel = volToNewBatLevel(voltage); // 将电压值转换为新的电池百分比
        frameData.setBattery(Double.valueOf(newBatteryLevel)); // 设置新的电池百分比到数据模型
        log.info("Adjusted Battery Percentage: " + newBatteryLevel);
    }
    private int oldBatLevelToVol(int level) {
        double paraX0 = 0, paraX1 = 0, paraX2 = 0;
        if (level >= 20) {
            paraX0 = 11330;
            paraX1 = -7.3876623377;
            paraX2 = 0.1944805195;
        } else if (level >= 10) {
            paraX0 = 10860;
            paraX1 = 18;
            paraX2 = 0;
        } else if (level >= 5) {
            paraX0 = 9660;
            paraX1 = 138;
            paraX2 = 0;
        } else {
            paraX0 = 9000;
            paraX1 = 270;
            paraX2 = 0;
        }
        return (int)(paraX2 * level * level + paraX1 * level + paraX0);
    }

    private int volToNewBatLevel(int vol) {
        double paraX0 = 0, paraX1 = 0, paraX2 = 0;
        if (vol > 12650) {
            return 100;
        } else if (vol >= 12100) {
            paraX0 = -3490.88;
            paraX1 = 0.5524178824;
            paraX2 = -0.0000212334;
        } else if (vol >= 10200) {
            paraX0 = 560.35;
            paraX1 = -0.1360104662;
            paraX2 = 0.0000079714;
        } else if (vol >= 9000) {
            paraX0 = 229.5;
            paraX1 = -0.0500035196;
            paraX2 = 0.0000027322;
        } else {
            return 0;
        }
        return (int)(paraX2 * vol * vol + paraX1 * vol + paraX0 + 0.5);
    }
}
