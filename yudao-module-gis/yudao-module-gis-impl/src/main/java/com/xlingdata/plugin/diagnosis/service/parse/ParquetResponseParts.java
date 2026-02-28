package com.xlingdata.plugin.diagnosis.service.parse;

public class ParquetResponseParts {
    private String metaJson;   // 第一部分 JSON 字符串
    private byte[] parquetData; // 第二部分 Parquet 字节流

    // getters/setters
    public String getMetaJson() {
        return metaJson;
    }

    public void setMetaJson(String metaJson) {
        this.metaJson = metaJson;
    }

    public byte[] getParquetData() {
        return parquetData;
    }

    public void setParquetData(byte[] parquetData) {
        this.parquetData = parquetData;
    }
}
