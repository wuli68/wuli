package cn.iocoder.yudao.module.gis.service.tcp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.serializer.Serializer;

import java.io.IOException;
import java.io.OutputStream;

@Slf4j
public class CustomSerializer implements Serializer<byte[]> {
    @Override
    public void serialize(byte[] object, OutputStream outputStream) throws IOException {
        if (object != null) {
            outputStream.write(object);
        }
    }
}