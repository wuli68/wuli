package cn.iocoder.yudao.module.gis.service.tcp;

import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Calendar;

import static cn.iocoder.yudao.module.gis.service.tcp.CustomDeserializer.FRAME_HEADER;

@Slf4j
public class ProtocolResponder {

    public byte[] generateConfirmationResponse(byte command, ParsedData parsedData) {
        ByteArrayOutputStream responseStream = new ByteArrayOutputStream();

        try {
            // Add frame header
            responseStream.write(FRAME_HEADER);
            responseStream.write(parsedData.protocolVersion);
            // Add timestamp (assuming it's 6 bytes long and you have a method to generate it)
            responseStream.write(generateTimestamp());

            // Add device ID (assuming it's 16 bytes long and you have a method to get it)
            responseStream.write(parsedData.deviceId.getBytes());

            // Add sequence number (assuming it's 1 byte long and you have a method to generate it)
            responseStream.write(parsedData.sequenceNumber);

            // Add command
            responseStream.write(command+(byte)1);

            // Add data length (assuming no data for confirmation messages)
            responseStream.write(0x00);

            // Add CRC16 (assuming you have a method to calculate it)
            byte[] crc = calculateCRC16(responseStream.toByteArray());
            responseStream.write(crc);

        } catch ( IOException e) {
            log.error("Io exception",e.getMessage());
        }

         byte[] responseData = responseStream.toByteArray();

        StringBuilder hexStringBuilder = new StringBuilder();
        for (byte b : responseData) {
            // 将字节转换为16进制字符串
            String hexString = String.format("%02X", b);
            // 追加到字符串构建器
            hexStringBuilder.append(hexString).append(" ");
        }
         // 输出格式化后的字符串
        log.info("write response data success:"+hexStringBuilder.toString().trim());
        return  responseData;
    }

    // Assuming you have a ParsedData class that contains the parsed details from the incoming message
// and a method getSequenceNumber() that returns the sequence number

    private byte[] generateTimestamp() {
        Calendar calendar = Calendar.getInstance();
        int year = calendar.get(Calendar.YEAR) - 2000; // year offset from 2000
        int month = calendar.get(Calendar.MONTH) + 1; // Calendar.MONTH is 0-based
        int day = calendar.get(Calendar.DAY_OF_MONTH);
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        int minute = calendar.get(Calendar.MINUTE);
        int second = calendar.get(Calendar.SECOND);

        return new byte[]{
                (byte) ((year / 10) * 16 + year % 10),
                (byte) ((month / 10) * 16 + month % 10),
                (byte) ((day / 10) * 16 + day % 10),
                (byte) ((hour / 10) * 16 + hour % 10),
                (byte) ((minute / 10) * 16 + minute % 10),
                (byte) ((second / 10) * 16 + second % 10)
        };
    }


    private byte[] calculateCRC16(byte[] data) {
        // Remove the header (first 2 bytes) from the data before calculating CRC
        byte[] dataWithoutHeader = new byte[data.length - 2];
        System.arraycopy(data, 2, dataWithoutHeader, 0, data.length - 2);

        int crc = CRC16.calculateCRC(dataWithoutHeader);
        return new byte[]{(byte) (crc >> 8),(byte) crc};

    }




// Assuming you have the aucCRCHi and aucCRCLo tables defined elsewhere in your code


}

