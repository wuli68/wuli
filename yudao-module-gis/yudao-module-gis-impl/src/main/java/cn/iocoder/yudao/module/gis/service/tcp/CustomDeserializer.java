package cn.iocoder.yudao.module.gis.service.tcp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.serializer.Deserializer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;


@Slf4j
public class CustomDeserializer implements Deserializer<byte[]> {
    public static final int MIN_LENGTH = 30;  //HEADER_LENGTH+2
    public static final int HEADER_LENGTH = 28;
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

    public static final byte[] FRAME_HEADER = {0x5A, 0x5A};

    private enum ParseState {
        WAITING_FOR_HEADER,
        READING_FRAME,
        VALIDATING_CRC
    }

    public byte[] deserialize(InputStream inputStream) throws IOException {
        ParseState state = ParseState.WAITING_FOR_HEADER;
        int expectedLength = MIN_LENGTH; // initial value

        while (true) {
            if(state!=ParseState.VALIDATING_CRC) {
                int nextByte = inputStream.read();
                if (nextByte == -1) {
                    closeConnection(inputStream);
                    return null;
                }

            buffer.write(nextByte);
            }
            switch (state) {
                case WAITING_FOR_HEADER:
                    if (buffer.size() >= 2) {
                        if (startsWith(buffer.toByteArray(), FRAME_HEADER)) {
                            state = ParseState.READING_FRAME;
                        } else {
                            byte[] oldBuffer = buffer.toByteArray();
                            buffer.reset();
                            buffer.write(oldBuffer, 1, oldBuffer.length - 1);
                        }
                    }
                    break;

                case READING_FRAME:
                    if (buffer.size() >= HEADER_LENGTH) {  // Minimum frame size to get data length
                        byte dataLength = buffer.toByteArray()[HEADER_LENGTH-1];  // 28th byte is the data length
                        expectedLength = HEADER_LENGTH + dataLength + 2;  // +2 for CRC16

                        if (buffer.size() >= expectedLength) {
                            state = ParseState.VALIDATING_CRC;
                            break;  // Exit the switch case to avoid checking for new frame header in this iteration
                        }
                    }

                    // Check for a new frame header in the buffer
                    for (int i = 0; i < buffer.size() - 1; i++) {
                        if (buffer.toByteArray()[i] == FRAME_HEADER[0] && buffer.toByteArray()[i + 1] == FRAME_HEADER[1]) {
                            if (i >= 25) {  // Ensure there's enough data before the new frame header
                                byte[] oldBuffer = buffer.toByteArray();
                                buffer.reset();
                                buffer.write(oldBuffer, i, oldBuffer.length - i);  // Keep the new detected frame header and subsequent bytes
                                state = ParseState.WAITING_FOR_HEADER;  // Reset state to start parsing from the new frame header
                                break;
                            }
                        }
                    }
                    break;

                case VALIDATING_CRC:
                    byte[] message = Arrays.copyOfRange(buffer.toByteArray(), 0, expectedLength);
                    byte[] remainingBuffer = Arrays.copyOfRange(buffer.toByteArray(), expectedLength, buffer.size());

                    if (isValidCRC(message)) {
                        buffer.reset();
                        buffer.write(remainingBuffer, 0, remainingBuffer.length);  // Keep the remaining bytes for the next frame
                        return message;
                    } else {
                        // Log the hex values of the message bytes
                        StringBuilder hexLog = new StringBuilder();
                        for (byte b : message) {
                            hexLog.append(String.format("%02X ", b));
                        }
                        // Log the hex string
                        log.info("CRC validation failed for bytes: " + hexLog.toString());

                        // If the length of the message matches the expected length, throw an exception
                        if (message.length == expectedLength) {
                            log.info("CRC16 validation failed and no new frame header found......");
                            buffer.reset();  // Clear the buffer and wait for new data
                            state = ParseState.WAITING_FOR_HEADER;
                        }

                        // Check for a new frame header in the remaining buffer
                        boolean foundNewFrameHeader = false;
                        for (int i = 0; i < remainingBuffer.length - 1; i++) {
                            if (remainingBuffer[i] == FRAME_HEADER[0] && remainingBuffer[i + 1] == FRAME_HEADER[1]) {
                                buffer.reset();
                                buffer.write(remainingBuffer, i, remainingBuffer.length - i);  // Keep the new detected frame header and subsequent bytes
                                state = ParseState.READING_FRAME;  // Change state to start parsing from the new frame header
                                foundNewFrameHeader = true;
                                break;
                            }
                        }

                        if (!foundNewFrameHeader) {
                            log.info("CRC16 validation failed and no new frame header found......");
                            buffer.reset();  // Clear the buffer and wait for new data
                            state = ParseState.WAITING_FOR_HEADER;
                        }

                    }
                    break;

            }
        }
    }




    private void closeConnection(InputStream inputStream) {
        try {
            if (inputStream != null) {
                inputStream.close();
            }
            // If you have an OutputStream, close it here
            // If you have a Socket, close it here
            log.info("Connection closed by client.");
        } catch (IOException e) {
            log.info("Error while closing connection: " + e.getMessage());
        }
    }

    private boolean startsWith(byte[] array, byte[] prefix) {
        if (array.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (array[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    public boolean isValidCRC(byte[] data) {
        // Assuming the last 2 bytes of data are the CRC16 value
        int receivedCRC = ((data[data.length - 2] & 0xFF) << 8) | (data[data.length - 1] & 0xFF);
        byte[] dataWithoutCRCAndHeader = new byte[data.length - 4];
        System.arraycopy(data, 2, dataWithoutCRCAndHeader, 0, data.length - 4);
        int computedCRC = CRC16.calculateCRC(dataWithoutCRCAndHeader);
        // Logging the compared CRC values
        log.info("Received CRC: " + String.format("%04X", receivedCRC));
        log.info("Computed CRC: " + String.format("%04X", computedCRC));

//        return true;
        return receivedCRC == computedCRC;
    }
    public static void main(String[] args) {
        // 定义十六进制字符串
        String hexString = "5A5A012404301452060000000020393933534D501900540049003A172404301452040000000000000000000000000000003202B8C3";
        String hex1String ="012405181220340000000020393933534D501900540049013B00";
        byte[] data = hexStringToByteArray(hex1String);

        int computedCRC = CRC16.calculateCRC(data);
        // Logging the compared CRC values
        log.info("Computed CRC: " + String.format("%04X", computedCRC));
        // 将十六进制字符串转换为字节数组
        CustomDeserializer customDeserializer=new CustomDeserializer();
        // 调用处理方法
        customDeserializer.isValidCRC(data);
    }

    // 将十六进制字符串转换为字节数组的方法
    public static byte[] hexStringToByteArray(String s) {
        int len = s.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            data[i / 2] = (byte) ((Character.digit(s.charAt(i), 16) << 4)
                    + Character.digit(s.charAt(i+1), 16));
        }
        return data;
    }
    // ... (Include the CRC16 class here or import it if it's in a separate file)
}


